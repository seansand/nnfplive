package com.uwalumni.seansand.nnfp

import groovy.xml.XmlSlurper
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.text.SimpleDateFormat

class NflOdds {

    private static final Logger LOG = LoggerFactory.getLogger(NflOdds)
    private static Map _oppsMap = new HashMap()

    static Map<String, Double> getOdds() {
        return getOdds(new ArrayList<String>())
    }

    static Map getOpps() {
        return _oppsMap
    }

    static Map<String, Double> getOdds(List<String> output, HttpFetcher httpFetcher = new HttpFetcher()) {
        String url = 'http://lines.gamblerspalace.com/'
        String xmlString = httpFetcher.getText(url)

        if (xmlString.contains('<?xml')) {
            xmlString = xmlString.substring(xmlString.indexOf('<?xml'))
        }

        def matchupList = []
        try {
            def slurper = new XmlSlurper().parseText(xmlString)
            def leagues = slurper.Leagues
            Set forceUnique = new HashSet()

            leagues.league.each { league ->
                if (league.@IdSport.toString().trim() == 'NFL' && league.@Description.toString().trim() == 'NFL') {
                    league.game.each { game ->
                        if (gameIsWithinAWeek(game) &&
                                (!forceUnique.contains(OddsMatchup.teamName(game.@htm.toString())))) {
                            forceUnique.add(OddsMatchup.teamName(game.@htm.toString()))

                            OddsMatchup m = new OddsMatchup(
                                    game.@htm.toString(),
                                    game.@vtm.toString(),
                                    game.line.@hsprdt.toString()
                            )
                            matchupList.add(m)

                            _oppsMap.put(m.homeTeam.trim(), m.awayTeam.trim())
                            _oppsMap.put(m.awayTeam.trim(), m.homeTeam.trim())
                        }
                    }
                }
            }

            def retVal = new LinkedHashMap<String, Double>()
            getValues(matchupList)

            matchupList.each { OddsMatchup m ->
                output.add(m.toString())
                retVal.put(m.awayTeam.trim(), (m.homeFavorite ? 1 : -1) * Double.valueOf(m.homeSpread))
                retVal.put(m.homeTeam.trim(), (m.homeFavorite ? -1 : 1) * Double.valueOf(m.homeSpread))
            }

            return retVal
        } catch (Exception e) {
            LOG.warn('Failed to parse NFL odds XML', e)
            return [:]
        }
    }

    static boolean gameIsWithinAWeek(def game) {
        long SIX_HOURS_MILLIS = 1000L * 60 * 60 * 6
        long EIGHTEEN_HOURS_MILLIS = 1000L * 60 * 60 * 18
        long ONE_DAY_MILLIS = 1000L * 60 * 60 * 24

        def sdf = new SimpleDateFormat('yyyyMMdd')
        String gameDateString = game.@gmdt.toString()

        Date gameDate = sdf.parse(gameDateString)
        long gameDateLong = gameDate.time + EIGHTEEN_HOURS_MILLIS
        long now = System.currentTimeMillis()
        Date nowDate = new Date(now - SIX_HOURS_MILLIS)
        String currWeekday = nowDate.toString().substring(0, 3)

        switch (currWeekday) {
            case 'Tue': return gameDateLong - now < ONE_DAY_MILLIS * 7
            case 'Wed': return gameDateLong - now < ONE_DAY_MILLIS * 6
            case 'Thu': return gameDateLong - now < ONE_DAY_MILLIS * 5
            case 'Fri': return gameDateLong - now < ONE_DAY_MILLIS * 4
            case 'Sat': return gameDateLong - now < ONE_DAY_MILLIS * 3
            case 'Sun': return gameDateLong - now < ONE_DAY_MILLIS * 2
            case 'Mon': return gameDateLong - now < ONE_DAY_MILLIS * 1
        }
        return false
    }

    static void getValues(List matchupList) {
        TreeMap map = new TreeMap()
        matchupList.each {
            while (map.containsKey(it.spread)) {
                it.spread = it.spread + 0.01
            }
            map.put(it.spread, it)
        }
        int counter = 1
        map.each {
            it.value.value = counter++
        }
    }

    static class OddsMatchup {
        String favorite = ''
        String otherTeam = ''
        String homeTeam = ''
        String awayTeam = ''
        String homeSpread = ''
        Boolean homeFavorite = true
        Double spread = 0.0
        Integer value = 0

        OddsMatchup(String home, String away, String homeSpreadIn) {
            homeTeam = teamName(home)
            awayTeam = teamName(away)
            homeSpread = homeSpreadIn
            homeFavorite = homeSpread.startsWith('-')

            homeSpread = homeSpread.replaceAll('\\+', '')
            homeSpread = homeSpread.replaceAll('-', '')
            homeSpread = homeSpread.replaceAll('\u00BD', '.5')
            homeSpread = homeSpread.replaceAll('Â½', '.5')
            homeSpread = homeSpread.replaceAll('n/a', '0')

            if (homeSpread == '') {
                homeSpread = '0'
            }
            spread = Double.valueOf(homeSpread)
            favorite = homeFavorite ? teamName(home) : teamName(away)
            otherTeam = homeFavorite ? teamName(away) : teamName(home)
        }

        @Override
        String toString() {
            String valStr = value.toString()
            if (valStr.size() == 1) {
                valStr = ' ' + valStr
            }
            return "$favorite $valStr   ($awayTeam @ $homeTeam) ${homeFavorite ? '-' : ' '}$homeSpread"
        }

        static String teamName(String name) {
            name = name.toUpperCase()
            if (name.contains('NFC')) return 'NFC'
            if (name.contains('AFC')) return 'AFC'
            if (name.contains('SEAT')) return 'SEA'
            if (name.contains('FRAN')) return 'SF '
            if (name.contains('ARIZ')) return 'ARI'
            if (name.contains('ST.')) return 'STL'
            if (name.contains('GREE')) return 'GB '
            if (name.contains('CHIC')) return 'CHI'
            if (name.contains('MINN')) return 'MIN'
            if (name.contains('DETR')) return 'DET'
            if (name.contains('ORLE')) return 'NO '
            if (name.contains('TAMP')) return 'TB '
            if (name.contains('CARO')) return 'CAR'
            if (name.contains('ATLA')) return 'ATL'
            if (name.contains('GIAN')) return 'NYG'
            if (name.contains('DALL')) return 'DAL'
            if (name.contains('WASH')) return 'WAS'
            if (name.contains('PHIL')) return 'PHI'
            if (name.contains('DIEG')) return 'SD '
            if (name.contains('DENV')) return 'DEN'
            if (name.contains('OAKL')) return 'OAK'
            if (name.contains('KANS')) return 'KC '
            if (name.contains('BALT')) return 'BAL'
            if (name.contains('CLEV')) return 'CLE'
            if (name.contains('CINC')) return 'CIN'
            if (name.contains('PITT')) return 'PIT'
            if (name.contains('INDI')) return 'IND'
            if (name.contains('HOUS')) return 'HOU'
            if (name.contains('TENN')) return 'TEN'
            if (name.contains('JACK')) return 'JAC'
            if (name.contains('MIAM')) return 'MIA'
            if (name.contains('JETS')) return 'NYJ'
            if (name.contains('ENGL')) return 'NE '
            if (name.contains('BUFF')) return 'BUF'
            throw new IllegalStateException("Team name $name not found")
        }
    }
}
