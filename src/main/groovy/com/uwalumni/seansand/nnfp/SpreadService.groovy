package com.uwalumni.seansand.nnfp

import groovy.xml.XmlSlurper

class SpreadService {

    private final HttpFetcher httpFetcher
    private final Random random = new Random()

    SpreadService(HttpFetcher httpFetcher = new HttpFetcher()) {
        this.httpFetcher = httpFetcher
    }

    RequestModel loadSpreads(int week, int year = Constants.currentSeasonYear()) {
        RequestModel request = new RequestModel()
        List<String> lines = []
        request.lines = lines
        request.week = week

        String uString = "https://api.myfantasyleague.com/${year}/export?TYPE=nflSchedule&L=&W=${week}&whatever=${random.nextInt()}"
        def urlResponse = httpFetcher.get(uString)
        if (urlResponse.responseCode != 200) {
            throw new IllegalStateException("Unexpected HTTP ${urlResponse.responseCode} fetching ${uString}")
        }

        def nflSchedule = new XmlSlurper().parseText(urlResponse.text)

        List<SpreadMatchup> matchupList1 = processXml1(nflSchedule)
        matchupList1.each { lines << it.toFirstString() }
        lines << ''

        List<SpreadMatchup> matchupList2 = processXml2(nflSchedule)
        matchupList2.each { lines << it.toSecondString() }

        return request
    }

    static List<SpreadMatchup> processXml1(def nflSchedule) {
        List<SpreadMatchup> allMatchups = []

        nflSchedule.matchup.each { m ->
            List<SpreadMatchup> twoTeams = []
            m.team.each { t ->
                twoTeams << new SpreadMatchup(pick: t.@id.toString())
            }
            allMatchups << new SpreadMatchup(pick: twoTeams[0].pick, opponent: twoTeams[1].pick)
        }

        return allMatchups
    }

    static List<SpreadMatchup> processXml2(def nflSchedule) {
        List<SpreadMatchup> allMatchups = []

        nflSchedule.matchup.each { m ->
            List<SpreadMatchup> twoTeams = []
            m.team.each { t ->
                String spreadString = t.@spread.toString()
                Double spread = 10 * Double.valueOf(spreadString ? spreadString : '0.0')
                twoTeams << new SpreadMatchup(pick: t.@id.toString(), spread: spread)
            }

            twoTeams[0].opponent = twoTeams[1].pick
            twoTeams[1].opponent = twoTeams[0].pick
            twoTeams[0].isHome = false
            twoTeams[1].isHome = true

            if (twoTeams[0].spread < twoTeams[1].spread) {
                allMatchups << twoTeams[0]
            } else {
                allMatchups << twoTeams[1]
            }
        }

        allMatchups.sort()
        int counter = 1
        allMatchups.each { it.rank = counter++ }

        return allMatchups
    }

    static class SpreadMatchup implements Comparable<SpreadMatchup> {
        String pick
        String opponent
        Double spread = 0.0
        Integer rank = 0
        Boolean isHome = false

        String rankToString() {
            return rank < 10 ? " ${rank}" : "${rank}"
        }

        String toFirstString() {
            return "${normalize(pick)} @ ${normalize(opponent)}"
        }

        String toSecondString() {
            String vs = isHome ? 'v' : '@'
            return "${normalize(pick)} ${rankToString()}  (${vs} ${normalize(opponent)}) ${spread / 10}"
        }

        @Override
        int compareTo(SpreadMatchup other) {
            return Double.compare(other.spread, this.spread)
        }

        static String normalize(String team) {
            switch (team) {
                case 'TBB': return 'TB '
                case 'SFO': return 'SF '
                case 'GBP': return 'GB '
                case 'KCC': return 'KC '
                case 'NEP': return 'NE '
                case 'NOS': return 'NO '
                case 'LVR': return 'LV '
                default:    return team
            }
        }
    }
}
