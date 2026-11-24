package com.uwalumni.seansand.nnfp

import groovy.xml.XmlSlurper

import java.util.regex.Matcher
import java.util.regex.Pattern

class NnfpService {

    static final String DEFAULT_PICKS_URL = 'https://www.dropbox.com/s/i9tomzuiummmpwt/picks.txt?dl=1&'

    private final HttpFetcher httpFetcher
    private final Random random = new Random()

    NnfpService(HttpFetcher httpFetcher = new HttpFetcher()) {
        this.httpFetcher = httpFetcher
    }

    RequestModel loadNnfp(Integer year = Constants.currentSeasonYear()) {
        RequestModel request = new RequestModel()

        def response = httpFetcher.get(DEFAULT_PICKS_URL + random.nextInt())
        if (response.responseCode != 200) {
            throw new IllegalStateException("Unexpected HTTP ${response.responseCode} fetching picks.txt")
        }
        if (!response.text.contains('NNFP Week')) {
            throw new IllegalStateException("picks.txt response did not contain 'NNFP Week'")
        }

        Pattern p = Pattern.compile('(([\\d]+))')
        Matcher m = p.matcher(response.text)
        if (!m.find()) {
            throw new IllegalStateException('Could not determine week number from picks.txt')
        }

        String week = m.group(1)
        request.week = week
        request.picksTxt = response.text
        request.grid = convertToMapOfMaps(response.text)

        String newestText = getNewestMflUrlResponse(week, year)
        request.mflXml = newestText

        Map<String, Double> oddsMap = [:]
        Map<String, String> oppsMap = [:]
        request.oddsMap = oddsMap
        request.oppsMap = oppsMap
        request.mfl = convertXmlToJson(newestText, oddsMap, oppsMap)

        return request
    }

    String getNewestMflUrlResponse(String week, int year) {
        List<String> responseTexts = []
        String uString = ''

        final int ATTEMPTS = 100
        final int SUCCESSES = 10

        int i
        for (i = 0; i < ATTEMPTS; ++i) {
            long r = System.nanoTime()
            uString = "https://api.myfantasyleague.com/${year}/export?TYPE=nflSchedule&L=&W=${week}&whatever=${r}"
            def thisResponse = httpFetcher.get(uString)

            if (thisResponse.responseCode == 200 && thisResponse.text != null) {
                responseTexts << thisResponse.text
                if (responseTexts.size() >= SUCCESSES) {
                    break
                }
            }
        }

        if (i == ATTEMPTS) {
            throw new RuntimeException("Could not get good response from ${uString} after ${ATTEMPTS} tries.")
        }

        List<Integer> trs = []
        (0..<SUCCESSES).each { int idx ->
            trs[idx] = timeRemaining(responseTexts[idx])
        }

        int minVal = trs.min()
        for (int j = 0; j < SUCCESSES; ++j) {
            if (trs[j] == minVal) {
                return responseTexts[j]
            }
        }
        return responseTexts[0]
    }

    Integer timeRemaining(String text) {
        try {
            def nflSchedule = new XmlSlurper().parseText(text)
            Integer totalTimeRemaining = 0
            nflSchedule.matchup.each { totalTimeRemaining += normalizeScore(it.@gameSecondsRemaining) }
            return totalTimeRemaining
        } catch (Exception e) {
            return 99999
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
