package com.uwalumni.seansand.nnfp

import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory
import spock.lang.Specification

import javax.script.ScriptEngine

/**
 * Runs the real utility.js + example.js in Nashorn to check the ESPN short-circuit in
 * getProjection and the exact-percentage display in displayNflProjections.
 */
class ExampleJsProjectionSpec extends Specification {

    ScriptEngine engine

    def setup() {
        engine = new NashornScriptEngineFactory().getScriptEngine('--language=es6')
        engine.eval('''
            var window = { location: { search: '' } };
            var $ = { inArray: function(v, arr) { return arr ? arr.indexOf(v) : -1; } };
            var captured = {};
            var document = {
                body: { innerHTML: '---&nbsp; DAL ARI BUF NE jsResultsGoHere' },
                getElementById: function(id) {
                    if (!captured[id]) { captured[id] = { innerHTML: '' }; }
                    return captured[id];
                }
            };
        ''')
        ['/public/js/utility.js', '/public/js/example.js'].each { String path ->
            String src = ExampleJsProjectionSpec.getResourceAsStream(path).getText('UTF-8')
            // Nashorn ES6 does not support array destructuring used in utility.js shuffle()
            src = src.replace('[array[i], array[j]] = [array[j], array[i]];',
                    'var _tmp = array[i]; array[i] = array[j]; array[j] = _tmp;')
            engine.eval(src)
        }
        engine.eval('''
            var mfl = {
                DAL: { opp: 'ARI', score: 24, oppScore: 6, remaining: 1809, home: '0', winProb: 0.9347 },
                ARI: { opp: 'DAL', score: 6, oppScore: 24, remaining: 1809, home: '1', winProb: 0.0653 },
                BUF: { opp: 'NE',  score: 0, oppScore: 0, remaining: 3600, home: '0' },
                NE:  { opp: 'BUF', score: 0, oppScore: 0, remaining: 3600, home: '1' }
            };
            var odds = { BUF: -7, NE: 7 };
        ''')
    }

    def "getProjection uses ESPN's win probability when present and the Gaussian model otherwise"() {
        when:
        engine.eval('''
            var winners = {}, losers = {};
            var REPS = 20000;
            for (var r = 0; r < REPS; r++) {
                getProjection(odds, mfl, ['DAL', 'ARI', 'BUF', 'NE'], winners, losers);
            }
            var dalPct = (winners.DAL || 0) / REPS;
            var bufPct = (winners.BUF || 0) / REPS;
        ''')
        double dalPct = engine.eval('dalPct') as double
        double bufPct = engine.eval('bufPct') as double

        then: 'DAL follows ESPN (93.47%), not the spread/score model'
        Math.abs(dalPct - 0.9347) < 0.01

        and: 'BUF has no ESPN probability, so the Gaussian model applies: P(N(0,13.86) > -7) ~ 69%'
        Math.abs(bufPct - 0.693) < 0.02
    }

    def "a certain ESPN probability always (or never) wins"() {
        when:
        engine.eval('''
            mfl.DAL.winProb = 1.0; mfl.ARI.winProb = 0.0;
            var w = {}, l = {};
            for (var r = 0; r < 2000; r++) { getProjection(odds, mfl, ['ARI', 'DAL'], w, l); }
        ''')

        then:
        (engine.eval('w.DAL') as int) == 2000
        engine.eval('w.ARI') == null
    }

    def "game tiles show ESPN's exact percentage, falling back to the simulated one"() {
        when: 'simulation says DAL 88% and BUF 70%, but ESPN says DAL 93.47%'
        engine.eval('''
            var projections = { overallNflWinners: { DAL: 4400, ARI: 600, BUF: 3500, NE: 1500 } };
            displayNflProjections(projections, mfl, { winners: [], ties: [] });
        ''')
        String html = engine.eval("captured['jsNflProjectionsGoHere'].innerHTML") as String

        then:
        html.contains('DAL 93%')
        !html.contains('DAL 88%')
        html.contains('BUF 70%')
        !html.contains('ARI ')  || !html.contains('ARI 12%')
    }
}
