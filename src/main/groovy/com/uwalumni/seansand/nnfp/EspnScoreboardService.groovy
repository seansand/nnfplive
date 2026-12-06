package com.uwalumni.seansand.nnfp

import groovy.json.JsonSlurper
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/**
 * Reads the ESPN NFL scoreboard feed, which is far more current and reliable than
 * the MFL nflSchedule export. Produces per-team maps in the same shape as the MFL
 * data the page already consumes (score, oppScore, opp, home, remaining), plus:
 *   state   - 'pre' | 'in' | 'post'
 *   winProb - ESPN live win probability for that team (0..1), or null
 *   spread  - pre-game point spread for that team (negative = favorite), or null
 */
class EspnScoreboardService {

    private static final Logger LOG = LoggerFactory.getLogger(EspnScoreboardService)

    static final String SCOREBOARD_URL =
            'https://site.web.api.espn.com/apis/site/v2/sports/football/nfl/scoreboard'
    static final int REGULAR_SEASON = 2

    private final HttpFetcher httpFetcher

    EspnScoreboardService(HttpFetcher httpFetcher = new HttpFetcher()) {
        this.httpFetcher = httpFetcher
    }

    /**
     * Returns team -> attrs for the requested regular-season week, or an empty map if the
     * feed is unavailable, unparseable, or currently showing a different week. Never throws.
     */
    Map<String, Map<String, Object>> fetchWeek(int year, int week) {
        try {
            def res = httpFetcher.get(SCOREBOARD_URL)
            if (res.responseCode != 200 || !res.text) {
                LOG.warn("ESPN scoreboard returned HTTP ${res.responseCode}; using MFL only")
                return [:]
            }
            Map feed = new JsonSlurper().parseText(res.text) as Map
            Map<String, Map<String, Object>> teams = parseWeek(feed, year, week)
            if (teams.isEmpty()) {
                LOG.info("ESPN scoreboard is showing season ${feed?.season?.year} type ${feed?.season?.type} " +
                        "week ${feed?.week?.number}; NNFP wants ${year} week ${week}. Ignoring ESPN.")
            }
            return teams
        } catch (Exception e) {
            LOG.warn('ESPN scoreboard unavailable; using MFL only', e)
            return [:]
        }
    }

    static Map<String, Map<String, Object>> parseWeek(Map feed, int year, int week) {
        if (asInt(feed?.season?.year) != year ||
                asInt(feed?.season?.type) != REGULAR_SEASON ||
                asInt(feed?.week?.number) != week) {
            return [:]
        }
        return parseEvents(feed)
    }

    static Map<String, Map<String, Object>> parseEvents(Map feed) {
        Map<String, Map<String, Object>> teams = new LinkedHashMap<>()

        feed?.events?.each { event ->
            def comp = event?.competitions?.getAt(0)
            def home = comp?.competitors?.find { it.homeAway == 'home' }
            def away = comp?.competitors?.find { it.homeAway == 'away' }
            if (!home?.team?.abbreviation || !away?.team?.abbreviation) {
                return
            }

            String homeId = toNnfpId(home.team.abbreviation)
            String awayId = toNnfpId(away.team.abbreviation)
            int homeScore = asInt(home.score)
            int awayScore = asInt(away.score)
            String state = comp.status?.type?.state?.toString()
            int remaining = remainingSeconds(comp.status)
            int period = comp.status?.period ? asInt(comp.status.period) : 1
            boolean isOt = (state == 'in' && period > 4)

            Double homeProb = null
            Double awayProb = null
            def prob = comp.situation?.lastPlay?.probability
            if (state == 'in' && prob?.homeWinPercentage != null && prob?.awayWinPercentage != null) {
                double h = prob.homeWinPercentage as double
                double a = prob.awayWinPercentage as double
                double sum = h + a              // drop tiePercentage and renormalize
                if (sum > 0) {
                    homeProb = h / sum
                    awayProb = a / sum
                }
            }

            String possessionId = (state == 'in') ? comp.situation?.possession?.toString() : null
            boolean homeHasBall = possessionId != null && home.team?.id?.toString() == possessionId
            boolean awayHasBall = possessionId != null && away.team?.id?.toString() == possessionId

            Double homeSpread = null
            def odds = comp.odds?.getAt(0)
            if (odds?.spread != null) {
                homeSpread = odds.spread as double   // ESPN spread is the home team's line
            }

            teams[homeId] = [score: homeScore, oppScore: awayScore, opp: awayId, home: '1',
                             remaining: remaining, state: state, winProb: homeProb,
                             spread: homeSpread, hasBall: homeHasBall, ot: isOt]
            teams[awayId] = [score: awayScore, oppScore: homeScore, opp: homeId, home: '0',
                             remaining: remaining, state: state, winProb: awayProb,
                             spread: homeSpread == null ? null : -homeSpread, hasBall: awayHasBall, ot: isOt]
        }

        return teams
    }

    /**
     * Same meaning as MFL's gameSecondsRemaining. A live game never returns 0, because
     * example.js treats remaining == 0 as a final score (e.g. end of Q4 before it goes final).
     */
    static int remainingSeconds(def status) {
        String state = status?.type?.state?.toString()
        if (state == 'post') {
            return 0
        }
        if (state != 'in') {
            return 3600
        }
        int period = status?.period ? asInt(status.period) : 1
        int clock = status?.clock != null ? (int) Math.round(status.clock as double) : 0
        int remaining = period <= 4 ? (4 - period) * 900 + clock : clock   // OT: clock only
        return Math.max(remaining, 1)
    }

    /** ESPN abbreviations -> NNFP ids (WSH->WAS here; JAX->JAC etc. via NnfpService.normalizeId). */
    static String toNnfpId(Object abbreviation) {
        String a = abbreviation.toString().toUpperCase().trim()
        return NnfpService.normalizeId(a == 'WSH' ? 'WAS' : a)
    }

    private static int asInt(Object value) {
        if (value == null) {
            return 0
        }
        String s = value.toString().trim()
        if (s == '') {
            return 0
        }
        return (int) Math.round(Double.parseDouble(s))
    }
}
