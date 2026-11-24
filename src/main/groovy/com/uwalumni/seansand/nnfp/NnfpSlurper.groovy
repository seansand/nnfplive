package com.uwalumni.seansand.nnfp

import groovy.xml.XmlSlurper
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class NnfpSlurper {

    private static final Logger LOG = LoggerFactory.getLogger(NnfpSlurper)

    String mYear
    List mWinners = []
    List mLosers = []
    List mTiers = []

    NnfpSlurper(int week, int year, HttpFetcher httpFetcher = new HttpFetcher()) {
        mYear = "$year"
        try {
            String mills = "${System.currentTimeMillis()}"
            String url = "https://api.myfantasyleague.com/${mYear}/export?TYPE=nflSchedule&L=&W=${week}&whatever=${mills}"
            String nflResultsString = httpFetcher.getText(url)
            def nflSchedule = new XmlSlurper().parseText(nflResultsString)

            nflSchedule.matchup.each {
                if (it.@gameSecondsRemaining.text() == '0') {
                    String score0Str = it.team[0].@score.text()
                    String score1Str = it.team[1].@score.text()

                    if (score0Str != '' && score1Str != '') {
                        int score0 = Integer.parseInt(score0Str)
                        int score1 = Integer.parseInt(score1Str)

                        if (score0 > score1) {
                            mWinners.add(it.team[0].@id.text())
                            mLosers.add(it.team[1].@id.text())
                        } else if (score0 < score1) {
                            mWinners.add(it.team[1].@id.text())
                            mLosers.add(it.team[0].@id.text())
                        } else {
                            mTiers.add(it.team[0].@id.text())
                            mTiers.add(it.team[1].@id.text())
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOG.warn('Failure reading results from MFL', e)
        }
    }

    boolean isLoser(String team) {
        return convert(team) in mLosers
    }

    boolean isWinner(String team) {
        return convert(team) in mWinners
    }

    boolean isTier(String team) {
        return convert(team) in mTiers
    }

    static String convert(String team) {
        team = team.toUpperCase().trim()
        switch (team) {
            case 'JAX': return 'JAC'
            case 'KC':  return 'KCC'
            case 'NO':  return 'NOS'
            case 'GB':  return 'GBP'
            case 'SF':  return 'SFO'
            case 'TB':  return 'TBB'
            case 'NE':  return 'NEP'
            case 'SD':  return 'LAC'
            case 'AZ':  return 'ARI'
            case 'ARZ': return 'ARI'
            case 'LA':  return 'LAR'
            default:    return team
        }
    }

    static String convertBack(String team) {
        team = team.toUpperCase().trim()
        switch (team) {
            case 'JAC': return 'JAX'
            case 'KCC': return 'KC'
            case 'NOS': return 'NO'
            case 'GBP': return 'GB'
            case 'SFO': return 'SF'
            case 'TBB': return 'TB'
            case 'NEP': return 'NE'
            case 'SDC': return 'LAC'
            case 'ARI': return 'ARZ'
            case 'RAM': return 'LAR'
            default:    return team
        }
    }

    void incrementGameCounter() {
    }
}
