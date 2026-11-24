package com.uwalumni.seansand.nnfp

class NnfpOddsReader {

    Map _oddsMap
    Map _oppsMap
    boolean _isWinner
    Random _r

    NnfpOddsReader() {
        _r = new Random()
        _oddsMap = NflOdds.getOdds()
        _oppsMap = NflOdds.getOpps()
    }

    boolean isLoser(String team) {
        return !_isWinner
    }

    boolean isWinner(String team) {
        double gaussian = _r.nextGaussian() * 13.86
        Double odds = _oddsMap.get(team)

        if (odds == null) {
            odds = _oddsMap.get(NnfpSlurper.convertBack(team))
        }
        if (odds == null) {
            throw new IllegalStateException("Unknown team = $team")
        }

        _isWinner = odds + gaussian <= 0.0
        return _isWinner
    }

    boolean isTier(String team) {
        assert false
        return false
    }

    void incrementGameCounter() {
    }

    Map getOpps() {
        return _oppsMap
    }
}
