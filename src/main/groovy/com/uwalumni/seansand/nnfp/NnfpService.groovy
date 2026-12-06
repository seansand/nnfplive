package com.uwalumni.seansand.nnfp

import groovy.xml.XmlSlurper
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.util.regex.Matcher
import java.util.regex.Pattern

class NnfpService {

    private static final Logger LOG = LoggerFactory.getLogger(NnfpService)

    static final String DEFAULT_PICKS_URL = 'https://www.dropbox.com/s/i9tomzuiummmpwt/picks.txt?dl=1&'
    static final int MFL_MAX_ATTEMPTS = 10

    private final HttpFetcher httpFetcher
    private final EspnScoreboardService espnService
    private final Random random = new Random()

    NnfpService() {
        this(new HttpFetcher())
    }

    NnfpService(HttpFetcher httpFetcher) {
        this(httpFetcher, new EspnScoreboardService(httpFetcher))
    }

    NnfpService(HttpFetcher httpFetcher, EspnScoreboardService espnService) {
        this.httpFetcher = httpFetcher
        this.espnService = espnService
    }

    RequestModel loadNnfp(Integer year = Constants.currentSeasonYear()) {
        RequestModel request = new RequestModel()

        def response = httpFetcher.get(DEFAULT_PICKS_URL + random.nextInt())
        if (response.responseCode != 200) {
            throw new IllegalStateException("Unexpected HTTP ${response.responseCode} fetching picks.txt")
        }
        String picksText = response.text

        if (!picksText.contains('NNFP Week')) {
            throw new IllegalStateException("picks.txt response did not contain 'NNFP Week'")
        }

        Pattern p = Pattern.compile('(([\\d]+))')
        Matcher m = p.matcher(picksText)
        if (!m.find()) {
            throw new IllegalStateException('Could not determine week number from picks.txt')
        }

        String week = m.group(1)
        request.week = week
        request.picksTxt = picksText
        request.grid = convertToMapOfMaps(picksText)

        Map<String, Double> oddsMap = [:]
        Map<String, String> oppsMap = [:]
        Map<String, Map<String, Object>> mfl = new LinkedHashMap<>()

        // 1. ESPN first: current scores, live win probability, and more accurate spreads.
        Map<String, Map<String, Object>> espn = espnService.fetchWeek(year, Integer.parseInt(week))

        // 2. MFL only as a backup if ESPN is unavailable/wrong week or missing any game or pre-game spread.
        String mflText = null
        if (needsMflBackup(espn, request.grid)) {
            mflText = fetchMflSchedule(week, year)
            if (mflText != null) {
                mfl = convertXmlToJson(mflText, oddsMap, oppsMap)
            }
        }

        if (mflText == null && espn.isEmpty()) {
            throw new RuntimeException("Could not get schedule for week ${week}: ESPN had no data and MFL failed " +
                    "${MFL_MAX_ATTEMPTS} times.")
        }

        mergeEspn(mfl, espn, oddsMap, oppsMap)

        request.mflXml = mflText ?: ''
        request.oddsMap = oddsMap
        request.oppsMap = oppsMap
        request.mfl = mfl
        return request
    }

    static boolean needsMflBackup(Map<String, Map<String, Object>> espn,
                                  Map<String, Map<String, String>> grid) {
        if (espn.isEmpty()) {
            return true
        }
        Set<String> neededTeams = new HashSet<>()
        grid?.values()?.each { Map<String, String> picks ->
            neededTeams.addAll(picks.keySet())
        }
        for (String team : neededTeams) {
            Map<String, Object> e = espn.get(team)
            if (e == null) {
                return true
            }
            if (e.state == 'pre' && e.spread == null) {
                return true
            }
        }
        return false
    }

    /**
     * Calls the MFL nflSchedule export until the first usable response (max MFL_MAX_ATTEMPTS).
     * Returns null if every attempt fails.
     */
    String fetchMflSchedule(String week, int year) {
        for (int i = 0; i < MFL_MAX_ATTEMPTS; ++i) {
            String uString = "https://api.myfantasyleague.com/${year}/export?TYPE=nflSchedule&L=&W=${week}&whatever=${System.nanoTime()}"
            try {
                def r = httpFetcher.get(uString)
                if (r.responseCode == 200 && r.text && isValidSchedule(r.text)) {
                    return r.text
                }
                LOG.warn("MFL attempt ${i + 1} unusable (HTTP ${r.responseCode})")
            } catch (Exception e) {
                LOG.warn("MFL attempt ${i + 1} failed: ${e.message}")
            }
        }
        LOG.warn("MFL failed ${MFL_MAX_ATTEMPTS} times for week ${week}")
        return null
    }

    static boolean isValidSchedule(String text) {
        try {
            def nflSchedule = new XmlSlurper().parseText(text)
            return nflSchedule.matchup.size() > 0
        } catch (Exception e) {
            return false
        }
    }

    /**
     * ESPN data is primary for all states (pre, in, post) and overwrites MFL scores,
     * remaining seconds, and spreads whenever ESPN has them. MFL fills any gaps.
     */
    static void mergeEspn(Map<String, Map<String, Object>> mfl,
                          Map<String, Map<String, Object>> espn,
                          Map<String, Double> oddsMap,
                          Map<String, String> oppsMap) {
        espn.each { String team, Map<String, Object> e ->
            Map<String, Object> t = mfl.computeIfAbsent(team) { new LinkedHashMap<String, Object>() }
            t.score = e.score
            t.oppScore = e.oppScore
            t.opp = e.opp
            t.home = e.home
            t.remaining = e.remaining
            t.source = 'espn'
            if (e.winProb != null) {
                t.winProb = e.winProb
            } else {
                t.remove('winProb')
            }
            if (e.hasBall) {
                t.hasBall = true
            } else {
                t.remove('hasBall')
            }
            if (e.ot) {
                t.ot = true
            } else {
                t.remove('ot')
            }

            oppsMap.put(team, e.opp as String)
            if (e.spread != null) {
                oddsMap.put(team, e.spread as Double)
            }
        }
    }

    static boolean stringContainsDigit(String str) {
        return str.contains('0') || str.contains('1') || str.contains('2') ||
                str.contains('3') || str.contains('4') || str.contains('5') ||
                str.contains('6') || str.contains('7') || str.contains('8') ||
                str.contains('9')
    }

    static Integer normalizeScore(Object text) {
        String s = text.toString()
        if (s.trim() == '') {
            return 0
        }
        return Integer.parseInt(s)
    }

    static String normalizeId(Object team) {
        String t = team.toString().toUpperCase().trim()
        switch (t) {
            case 'JAX': return 'JAC'
            case 'KCC': return 'KC'
            case 'NOS': return 'NO'
            case 'GBP': return 'GB'
            case 'SFO': return 'SF'
            case 'TBB': return 'TB'
            case 'NEP': return 'NE'
            case 'SDC': return 'LAC'
            case 'ARZ': return 'ARI'
            case 'AZ':  return 'ARI'
            case 'RAM': return 'LAR'
            case 'LVR': return 'LV'
            case 'OAK': return 'LV'
            default:    return t
        }
    }

    static Map convertXmlToJson(String text,
                                Map<String, Double> oddsMap,
                                Map<String, String> oppsMap) {
        def mapOfMaps = new LinkedHashMap<String, LinkedHashMap<String, Object>>()
        def nflSchedule = new XmlSlurper().parseText(text)

        nflSchedule.matchup.each { m ->
            Map prevMap = null
            String prevOpp = ''
            Integer prevScore = 0

            m.team.each { t ->
                String teamId = normalizeId(t.@id)
                Integer teamScore = normalizeScore(t.@score)
                Integer secsRemaining = normalizeScore(m.@gameSecondsRemaining)
                String isHome = t.@isHome.toString()

                String spreadString = t.@spread.toString()
                Double spread = Double.valueOf(spreadString ? spreadString : '0.0')

                Map<String, Object> attrs = [:]
                mapOfMaps.put(teamId, attrs)
                attrs.put('score', teamScore)
                attrs.put('remaining', secsRemaining)
                attrs.put('home', isHome)

                if (prevMap == null) {
                    prevMap = attrs
                    prevScore = teamScore
                    prevOpp = teamId
                } else {
                    oddsMap.put(teamId, spread)
                    oddsMap.put(prevOpp, -spread)
                    oppsMap.put(teamId, prevOpp)
                    oppsMap.put(prevOpp, teamId)

                    attrs.put('oppScore', prevScore)
                    attrs.put('opp', prevOpp)
                    prevMap.put('oppScore', teamScore)
                    prevMap.put('opp', teamId)
                    prevMap = null
                }
            }
        }

        return mapOfMaps
    }

    static Map<String, Map<String, String>> convertToMapOfMaps(String text) {
        def mapOfMaps = new LinkedHashMap<String, LinkedHashMap<String, String>>()
        def lines = text.split('\n')

        for (int i in (0..<lines.size())) {
            if (lines[i].contains('NNFP')) {
                continue
            }

            if (lines[i].contains('RAJIV') || lines[i].contains('SEAN')) {
                def players = lines[i].split().findAll { it.trim().size() > 0 }
                players.each {
                    mapOfMaps.put(it, [:])
                }
                continue
            }

            if (stringContainsDigit(lines[i])) {
                def teamsPoints = lines[i].split()
                int j = 0
                mapOfMaps.keySet().each { player ->
                    Map guessMap = mapOfMaps.get(player)
                    guessMap.put(teamsPoints[j], teamsPoints[j + 1])
                    j += 2
                }
            }
        }

        return mapOfMaps
    }
}
