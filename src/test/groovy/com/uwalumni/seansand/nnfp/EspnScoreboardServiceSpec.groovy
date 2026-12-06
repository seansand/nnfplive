package com.uwalumni.seansand.nnfp

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import spock.lang.Specification

class EspnScoreboardServiceSpec extends Specification {

    static Map loadFixture() {
        InputStream stream = EspnScoreboardServiceSpec.getResourceAsStream('/espn/scoreboard-preseason-wk3.json')
        return new JsonSlurper().parse(stream, 'UTF-8') as Map
    }

    static HttpFetcher fakeFetcher(int code, String body) {
        return new HttpFetcher() {
            @Override
            HttpFetcher.HttpResult get(String urlString) {
                return new HttpFetcher.HttpResult(responseCode: code, text: body)
            }
        }
    }

    static boolean near(Object actual, double expected) {
        return actual != null && Math.abs((actual as double) - expected) < 1e-9
    }

    def "parses an in-progress game with ESPN's live win probability"() {
        when:
        Map teams = EspnScoreboardService.parseEvents(loadFixture())

        then: 'DAL @ ARI, 0:09 left in the 2nd quarter'
        teams.DAL.score == 24
        teams.DAL.oppScore == 6
        teams.DAL.opp == 'ARI'
        teams.DAL.home == '0'
        teams.DAL.state == 'in'
        teams.DAL.remaining == 2 * 900 + 9
        near(teams.DAL.winProb, 0.9347)
        !teams.DAL.hasBall

        teams.ARI.home == '1'
        teams.ARI.opp == 'DAL'
        teams.ARI.remaining == 1809
        near(teams.ARI.winProb, 0.0653)
        teams.ARI.hasBall == true
    }

    def "parses finished and not-yet-started games without a win probability"() {
        when:
        Map teams = EspnScoreboardService.parseEvents(loadFixture())

        then: 'PHI @ NE is final'
        teams.NE.score == 24
        teams.PHI.score == 21
        teams.NE.state == 'post'
        teams.NE.remaining == 0
        teams.NE.winProb == null
        !teams.NE.hasBall

        and: 'SEA @ TEN has not started; ESPN spread is the home line (TEN -4.5)'
        teams.TEN.state == 'pre'
        teams.TEN.remaining == 3600
        teams.TEN.winProb == null
        !teams.TEN.hasBall
        near(teams.TEN.spread, -4.5)
        near(teams.SEA.spread, 4.5)
    }

    def "maps ESPN abbreviations to NNFP team ids"() {
        when:
        Map teams = EspnScoreboardService.parseEvents(loadFixture())

        then:
        teams.size() == 32
        teams.containsKey('WAS') && !teams.containsKey('WSH')
        teams.containsKey('JAC') && !teams.containsKey('JAX')
        teams.WAS.opp == 'DET'
    }

    def "computes remaining seconds like MFL's gameSecondsRemaining, never 0 for a live game"() {
        expect:
        EspnScoreboardService.remainingSeconds(status) == expected

        where:
        status                                              || expected
        [type: [state: 'pre'], period: 0, clock: 0]          || 3600
        [type: [state: 'post'], period: 4, clock: 0]         || 0
        [type: [state: 'in'], period: 1, clock: 900]         || 3600
        [type: [state: 'in'], period: 2, clock: 0]           || 1800   // halftime
        [type: [state: 'in'], period: 3, clock: 300.4]       || 1200
        [type: [state: 'in'], period: 4, clock: 0]           || 1      // end of Q4, not final yet
        [type: [state: 'in'], period: 5, clock: 450]         || 450    // overtime
    }

    def "parseWeek only accepts the requested regular-season week"() {
        given:
        Map feed = loadFixture()
        Map regular = new JsonSlurper().parseText(JsonOutput.toJson(feed)) as Map
        regular.season = [year: 2026, type: 2]
        regular.week = [number: 3]

        expect: 'the fixture itself is preseason week 3'
        EspnScoreboardService.parseWeek(feed, 2026, 3).isEmpty()

        and:
        EspnScoreboardService.parseWeek(regular, 2026, 3).size() == 32
        EspnScoreboardService.parseWeek(regular, 2026, 4).isEmpty()
        EspnScoreboardService.parseWeek(regular, 2025, 3).isEmpty()
    }

    def "fetchWeek never throws; bad responses yield no ESPN data"() {
        expect:
        new EspnScoreboardService(fakeFetcher(500, 'oops')).fetchWeek(2026, 3).isEmpty()
        new EspnScoreboardService(fakeFetcher(200, '<html>not json</html>')).fetchWeek(2026, 3).isEmpty()
        new EspnScoreboardService(new HttpFetcher() {
            @Override
            HttpFetcher.HttpResult get(String urlString) { throw new IOException('network down') }
        }).fetchWeek(2026, 3).isEmpty()
    }

    def "fetchWeek returns parsed teams for the matching week"() {
        given:
        Map feed = loadFixture()
        feed.season = [year: 2026, type: 2]
        String body = JsonOutput.toJson(feed)

        when:
        Map teams = new EspnScoreboardService(fakeFetcher(200, body)).fetchWeek(2026, 3)

        then:
        teams.size() == 32
        near(teams.DAL.winProb, 0.9347)
    }

    def "marks in-progress overtime games with ot=true"() {
        given:
        Map feed = [events: [[competitions: [[
                status: [type: [state: 'in'], period: 5, clock: 450],
                competitors: [
                        [homeAway: 'home', score: '20', team: [id: '1', abbreviation: 'NE']],
                        [homeAway: 'away', score: '20', team: [id: '2', abbreviation: 'BUF']]
                ]
        ]]]]]

        when:
        Map teams = EspnScoreboardService.parseEvents(feed)

        then:
        teams.NE.ot == true
        teams.BUF.ot == true
        teams.NE.remaining == 450
    }
}
