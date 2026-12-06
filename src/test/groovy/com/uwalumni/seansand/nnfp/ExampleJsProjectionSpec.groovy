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
            var $ = {
                inArray: function(v, arr) { return arr ? arr.indexOf(v) : -1; },
                map: function(obj, fn) {
                    var res = [];
                    if (Array.isArray(obj)) {
                        for (var i = 0; i < obj.length; i++) { res.push(fn(obj[i], i)); }
                    } else {
                        for (var k in obj) { if (obj.hasOwnProperty(k)) { res.push(fn(obj[k], k)); } }
                    }
                    return res;
                }
            };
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

    def "game tiles show a possession dot before the team with the ball"() {
        when:
        engine.eval('''
            mfl.ARI.hasBall = true;
            var projections = { overallNflWinners: { DAL: 4400, ARI: 600, BUF: 3500, NE: 1500 } };
            displayNflProjections(projections, mfl, { winners: [], ties: [] });
        ''')
        String html = engine.eval("captured['jsNflProjectionsGoHere'].innerHTML") as String

        then:
        html.contains("<span class='poss-dot' title='Possession'></span>ARI 6")
        !html.contains("<span class='poss-dot' title='Possession'></span>DAL")
    }

    def "getProjections computes exact probabilities and splits ties when <= 12 games remain"() {
        when:
        engine.eval('''
            var smallMfl = {
                DAL: { opp: 'ARI', score: 24, oppScore: 6, remaining: 1809, home: '0', winProb: 0.8 },
                ARI: { opp: 'DAL', score: 6, oppScore: 24, remaining: 1809, home: '1', winProb: 0.2 },
                BUF: { opp: 'NE',  score: 0, oppScore: 0, remaining: 3600, home: '0', winProb: 0.6 },
                NE:  { opp: 'BUF', score: 0, oppScore: 0, remaining: 3600, home: '1', winProb: 0.4 }
            };
            var smallGrid = {
                SEAN:  { DAL: '2', BUF: '1' },
                RAJIV: { ARI: '2', BUF: '1' },
                CHAD:  { ARI: '2', NE:  '1' }
            };
            // Outcomes (lowest missed pts wins):
            // DAL+BUF (0.48): SEAN 0, RAJIV 2, CHAD 3 -> SEAN
            // DAL+NE  (0.32): SEAN 1, RAJIV 3, CHAD 2 -> SEAN
            // ARI+BUF (0.12): SEAN 2, RAJIV 0, CHAD 1 -> RAJIV
            // ARI+NE  (0.08): SEAN 3, RAJIV 1, CHAD 0 -> CHAD
            var p = getProjections({ winners: [], losers: [], ties: [] }, [], smallGrid, {}, smallMfl, ['DAL', 'ARI', 'BUF', 'NE']);
            var seanWin  = getOnlyVal(fetchKeyInArray(p.playerWinsArray, 'SEAN'));
            var rajivWin = getOnlyVal(fetchKeyInArray(p.playerWinsArray, 'RAJIV'));
            var chadWin  = getOnlyVal(fetchKeyInArray(p.playerWinsArray, 'CHAD'));

            // Tie-splitting test: 1 game (DAL 0.8 / ARI 0.2), both players pick identically -> 50/50 exact
            var tieGrid = { A: { DAL: '1' }, B: { DAL: '1' } };
            var tp = getProjections({ winners: [], losers: [], ties: [] }, [], tieGrid, {}, smallMfl, ['DAL', 'ARI']);
            var aWin = getOnlyVal(fetchKeyInArray(tp.playerWinsArray, 'A'));
            var bWin = getOnlyVal(fetchKeyInArray(tp.playerWinsArray, 'B'));
        ''')

        then:
        Math.abs((engine.eval('p.totalWeight') as double) - 1.0) < 1e-9
        Math.abs((engine.eval('seanWin') as double) - 0.80) < 1e-9
        Math.abs((engine.eval('rajivWin') as double) - 0.12) < 1e-9
        Math.abs((engine.eval('chadWin') as double) - 0.08) < 1e-9
        Math.abs((engine.eval('aWin') as double) - 0.50) < 1e-9
        Math.abs((engine.eval('bWin') as double) - 0.50) < 1e-9
    }

    def "estimateGaussianWinProb uses exact normal CDF for pre-game spreads"() {
        expect:
        Math.abs((engine.eval('estimateGaussianWinProb(0, 0, 3600, -7)') as double) - 0.6932) < 0.002
        Math.abs((engine.eval('estimateGaussianWinProb(0, 0, 3600, 0)') as double) - 0.5) < 1e-6
    }

    def "sortInGridOrder ignores player names like SEAN in thead and orders by tbody pick rows"() {
        when:
        engine.eval('''
            captured['picks'] = {
                innerHTML: "<table><thead><tr><th>RYAN</th><th>SEAN</th></tr></thead>" +
                           "<tbody><tr><td data-team='BUF'>BUF</td><td data-team='NE'>NE</td></tr>" +
                           "<tr><td data-team='DAL'>DAL</td><td data-team='SEA'>SEA</td></tr></tbody></table>"
            };
            var sorted = sortInGridOrder([
                "<div ateamn=DAL hteamn=SEA >DAL @ SEA</div>",
                "<div ateamn=BUF hteamn=NE >BUF @ NE</div>"
            ]);
        ''')

        then:
        engine.eval('sorted[0]') == '<div ateamn=BUF hteamn=NE >BUF @ NE</div>'
        engine.eval('sorted[1]') == '<div ateamn=DAL hteamn=SEA >DAL @ SEA</div>'
    }

    def "game tiles prefix OT on overtime games"() {
        when:
        engine.eval('''
            mfl.DAL.remaining = 450;
            mfl.DAL.ot = true;
            mfl.ARI.remaining = 450;
            mfl.ARI.ot = true;
            var projections = { overallNflWinners: { DAL: 4400, ARI: 600, BUF: 3500, NE: 1500 } };
            displayNflProjections(projections, mfl, { winners: [], ties: [] });
        ''')
        String html = engine.eval("captured['jsNflProjectionsGoHere'].innerHTML") as String

        then:
        html.contains('OT 7:30')
    }
}
