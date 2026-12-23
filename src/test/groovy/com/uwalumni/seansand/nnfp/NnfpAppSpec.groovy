package com.uwalumni.seansand.nnfp

import io.javalin.Javalin
import spock.lang.Specification

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

class NnfpAppSpec extends Specification {

    static final String SAMPLE_PICKS = '''NNFP Week (5)
         RAJIV    SEAN
BUF  3   NE  12   BUF  2
MIA  4   SF   1   MIA 11
'''

    static final String SAMPLE_MFL_XML_NEWER = '''<nflSchedule week="5">
  <matchup gameSecondsRemaining="0">
    <team id="BUF" score="24" isHome="0" spread="-3.5"/>
    <team id="NEP" score="17" isHome="1" spread="3.5"/>
  </matchup>
  <matchup gameSecondsRemaining="1200">
    <team id="MIA" score="10" isHome="0" spread="-2.5"/>
    <team id="SFO" score="14" isHome="1" spread="2.5"/>
  </matchup>
</nflSchedule>'''

    static final String SAMPLE_MFL_XML_OLDER = '''<nflSchedule week="5">
  <matchup gameSecondsRemaining="3600">
    <team id="BUF" score="0" isHome="0" spread="-3.5"/>
    <team id="NEP" score="0" isHome="1" spread="3.5"/>
  </matchup>
  <matchup gameSecondsRemaining="3600">
    <team id="MIA" score="0" isHome="0" spread="-2.5"/>
    <team id="SFO" score="0" isHome="1" spread="2.5"/>
  </matchup>
</nflSchedule>'''

    static final String SAMPLE_WEBMAPPING = '''---
hello https://example.com/hello.txt?dl=0
+++
txt text/plain
'''

    static HttpFetcher fakeFetcher(Closure<HttpFetcher.HttpResult> handler) {
        return new HttpFetcher() {
            @Override
            HttpFetcher.HttpResult get(String urlString, Map<String, String> headers) {
                return handler.call(urlString)
            }
        }
    }

    static final String SAMPLE_ESPN_WK5_JSON = '''{
  "season": { "year": 2026, "type": 2 },
  "week": { "number": 5 },
  "events": [
    {
      "competitions": [
        {
          "status": { "type": { "state": "in" }, "period": 3, "clock": 300 },
          "competitors": [
            { "homeAway": "home", "team": { "abbreviation": "NE" },  "score": "7" },
            { "homeAway": "away", "team": { "abbreviation": "BUF" }, "score": "14" }
          ],
          "situation": {
            "lastPlay": {
              "probability": { "homeWinPercentage": 0.25, "awayWinPercentage": 0.75 }
            }
          }
        }
      ]
    },
    {
      "competitions": [
        {
          "status": { "type": { "state": "pre" }, "period": 0, "clock": 0 },
          "competitors": [
            { "homeAway": "home", "team": { "abbreviation": "SF" },  "score": "0" },
            { "homeAway": "away", "team": { "abbreviation": "MIA" }, "score": "0" }
          ],
          "odds": [ { "spread": 2.5 } ]
        }
      ]
    }
  ]
}'''

    def "NnfpService uses ESPN alone without calling MFL when ESPN covers all teams and spreads"() {
        given:
        int mflCall = 0
        HttpFetcher stubFetcher = fakeFetcher { String url ->
            if (url.contains('picks.txt')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_PICKS)
            }
            if (url.contains('site.web.api.espn.com')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_ESPN_WK5_JSON)
            }
            mflCall++
            return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_MFL_XML_OLDER)
        }
        NnfpService service = new NnfpService(stubFetcher)

        when:
        RequestModel model = service.loadNnfp(2026)

        then: 'MFL is not called when ESPN covers every picked team and pre-game spread'
        mflCall == 0
        model.week == '5'
        model.picksTxt.contains('NNFP Week (5)')
        model.grid['RAJIV']['BUF'] == '3'
        model.grid['SEAN']['NE'] == '12'
        model.mfl['BUF']['score'] == 14
        model.mfl['BUF']['oppScore'] == 7
        model.mfl['BUF']['remaining'] == 1200
        model.mfl['BUF']['source'] == 'espn'
        Math.abs((model.mfl['BUF']['winProb'] as double) - 0.75d) < 1e-9
        model.mfl['SF']['remaining'] == 3600
        model.mfl['SF']['source'] == 'espn'
        model.oddsMap['SF'] == 2.5d
        model.oddsMap['MIA'] == -2.5d
    }

    def "NnfpService uses MFL backup (stopping at first success) when ESPN is missing a pre-game spread"() {
        given:
        String espnMissingSpread = SAMPLE_ESPN_WK5_JSON.replace('"odds": [ { "spread": 2.5 } ]', '"odds": []')
        int mflCall = 0
        HttpFetcher stubFetcher = fakeFetcher { String url ->
            if (url.contains('picks.txt')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_PICKS)
            }
            if (url.contains('site.web.api.espn.com')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: espnMissingSpread)
            }
            mflCall++
            if (mflCall == 1) {
                return new HttpFetcher.HttpResult(responseCode: 500, text: 'error')
            }
            return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_MFL_XML_OLDER)
        }
        NnfpService service = new NnfpService(stubFetcher)

        when:
        RequestModel model = service.loadNnfp(2026)

        then: 'MFL is called as backup and stops at first success'
        mflCall == 2
        model.mfl['BUF']['score'] == 14
        model.mfl['BUF']['source'] == 'espn'
        model.oddsMap['MIA'] == -2.5d
        model.oddsMap['SF'] == 2.5d
    }

    def "NnfpService renders from ESPN alone if ESPN is missing a spread and all MFL attempts fail"() {
        given:
        String espnMissingSpread = SAMPLE_ESPN_WK5_JSON.replace('"odds": [ { "spread": 2.5 } ]', '"odds": []')
        int mflCall = 0
        HttpFetcher stubFetcher = fakeFetcher { String url ->
            if (url.contains('picks.txt')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_PICKS)
            }
            if (url.contains('site.web.api.espn.com')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: espnMissingSpread)
            }
            mflCall++
            return new HttpFetcher.HttpResult(responseCode: 500, text: 'down')
        }
        NnfpService service = new NnfpService(stubFetcher)

        when:
        RequestModel model = service.loadNnfp(2026)

        then:
        mflCall == NnfpService.MFL_MAX_ATTEMPTS
        model.mfl['BUF']['score'] == 14
        model.mfl['SF']['remaining'] == 3600
    }

    def "NnfpService ignores ESPN when ESPN is unavailable or on a different week"() {
        given:
        String wrongWeekEspn = SAMPLE_ESPN_WK5_JSON.replace('"number": 5', '"number": 6')
        HttpFetcher stubFetcher = fakeFetcher { String url ->
            if (url.contains('picks.txt')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_PICKS)
            }
            if (url.contains('site.web.api.espn.com')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: wrongWeekEspn)
            }
            return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_MFL_XML_NEWER)
        }
        NnfpService service = new NnfpService(stubFetcher)

        when:
        RequestModel model = service.loadNnfp(2026)

        then:
        model.mfl['NE']['score'] == 17
        model.mfl['BUF']['opp'] == 'NE'
        model.mfl['BUF']['source'] == null
        model.oddsMap['NE'] == 3.5d
        model.oddsMap['BUF'] == -3.5d
    }

    def "SpreadService formats matchups and ranks by spread"() {
        given:
        HttpFetcher stubFetcher = fakeFetcher {
            new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_MFL_XML_NEWER)
        }
        SpreadService service = new SpreadService(stubFetcher)

        when:
        RequestModel model = service.loadSpreads(5, 2026)

        then:
        model.week == 5
        model.lines.contains('BUF @ NE ')
        model.lines.contains('MIA @ SF ')
        model.lines.any { it.contains('MIA  1  (@ SF ) -2.5') }
        model.lines.any { it.contains('BUF  2  (@ NE ) -3.5') }
    }

    def "TemplateRenderer renders nnfp.gtpl, spread.gtpl, nflpicks.gtpl, and datetime.gtpl cleanly"() {
        given:
        TemplateRenderer renderer = new TemplateRenderer()
        RequestModel nnfpModel = new RequestModel()
        nnfpModel.week = '5'
        nnfpModel.picksTxt = SAMPLE_PICKS
        nnfpModel.oddsMap = [BUF: -3.5d, NE: 3.5d]
        nnfpModel.oppsMap = [BUF: 'NE', NE: 'BUF']
        nnfpModel.grid = [RAJIV: [BUF: '3'], SEAN: [NE: '12']]
        nnfpModel.mfl = [BUF: [score: 24, remaining: 0, home: '0', oppScore: 17, opp: 'NE']]
        nnfpModel.mflXml = SAMPLE_MFL_XML_NEWER

        RequestModel spreadModel = new RequestModel()
        spreadModel.week = 5
        spreadModel.lines = ['BUF @ NE ', '', 'BUF  1  (@ NE ) -3.5']

        RequestModel picksModel = new RequestModel()
        picksModel.title = 'NFL Picks'
        picksModel.picks = ['BUF  1   (BUF @ NE ) -3.5']

        RequestModel dtModel = new RequestModel()
        dtModel.setAttribute('datetime', 'Tue Nov 24 16:30:00 CST 2026')

        when:
        String nnfpHtml = renderer.render('nnfp.gtpl', nnfpModel)
        String spreadHtml = renderer.render('spread.gtpl', spreadModel)
        String picksHtml = renderer.render('nflpicks.gtpl', picksModel)
        String dtHtml = renderer.render('datetime.gtpl', dtModel)

        then:
        nnfpHtml.contains('NNFP Live')
        nnfpHtml.contains('WEEK 5')
        nnfpHtml.contains('id="grid"')
        nnfpHtml.contains('toggleAutoRefresh')
        spreadHtml.contains('NNFP Spreads (Week 5)')
        spreadHtml.contains('BUF @ NE')
        picksHtml.contains('NFL Picks')
        picksHtml.contains('BUF')
        dtHtml.contains('Tue Nov 24 16:30:00 CST 2026')
    }

    def "Javalin App serves ported routes, static files, and excludes /pebblecards"() {
        given:
        HttpFetcher stubFetcher = fakeFetcher { String url ->
            if (url.contains('picks.txt')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_PICKS)
            }
            if (url.contains('site.web.api.espn.com')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_ESPN_WK5_JSON)
            }
            if (url.contains('webmapping.txt')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_WEBMAPPING, bytes: SAMPLE_WEBMAPPING.bytes)
            }
            if (url.contains('hello.txt')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: 'hello dx', bytes: 'hello dx'.bytes)
            }
            if (url.contains('/www/')) {
                return new HttpFetcher.HttpResult(responseCode: 200, text: '<html>www ok</html>', bytes: '<html>www ok</html>'.bytes)
            }
            return new HttpFetcher.HttpResult(responseCode: 200, text: SAMPLE_MFL_XML_NEWER)
        }
        Javalin app = App.createApp(
                0,
                new NnfpService(stubFetcher),
                new SpreadService(stubFetcher),
                new NflPicksService(),
                new ProxyService(stubFetcher),
                new LegacyNnfpService(stubFetcher),
                new TemplateRenderer()
        ).start()
        int port = app.port()
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()

        when:
        def rootResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def nnfpResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/nnfp")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def spreadResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/spread?5")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def dtResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/datetime")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def wwwResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/www/links.html")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def dxResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/dx/hello")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def validatorResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/nnfpvalidator.html")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def connect4Resp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/connect4.html")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def pebbleResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/pebblecards")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def faviconResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/favicon.ico")).GET().build(), HttpResponse.BodyHandlers.ofString())

        then:
        rootResp.statusCode() == 200
        rootResp.body().contains('WEEK 5')
        nnfpResp.statusCode() == 200
        nnfpResp.body().contains('WEEK 5')
        spreadResp.statusCode() == 200
        spreadResp.body().contains('NNFP Spreads (Week 5)')
        dtResp.statusCode() == 200
        dtResp.body().contains('The current date and time:')
        wwwResp.statusCode() == 200
        wwwResp.body().contains('www ok')
        dxResp.statusCode() == 200
        dxResp.body() == 'hello dx'
        validatorResp.statusCode() == 200
        validatorResp.body().contains('NNFP Validator')
        connect4Resp.statusCode() == 200
        connect4Resp.body().contains('Connect 4')
        pebbleResp.statusCode() == 404
        faviconResp.statusCode() == 302
        faviconResp.headers().firstValue('location').get().endsWith('/images/srsico.png')

        cleanup:
        app?.stop()
    }

    def "GoogleDriveService serves files, subfolders, and handles errors on /public/*"() {
        given:
        HttpFetcher driveFetcher = fakeFetcher { String url ->
            if (url.contains('name+%3D+%27hello.html%27')) {
                String json = '{"files":[{"id":"file-1","name":"hello.html","mimeType":"text/html"}]}'
                return new HttpFetcher.HttpResult(responseCode: 200, text: json, bytes: json.bytes)
            }
            if (url.contains('name+%3D+%27sub%27')) {
                String json = '{"files":[{"id":"folder-sub","name":"sub","mimeType":"application/vnd.google-apps.folder"}]}'
                return new HttpFetcher.HttpResult(responseCode: 200, text: json, bytes: json.bytes)
            }
            if (url.contains('%27folder-sub%27+in+parents') && url.contains('name+%3D+%27note.txt%27')) {
                String json = '{"files":[{"id":"file-2","name":"note.txt","mimeType":"text/plain"}]}'
                return new HttpFetcher.HttpResult(responseCode: 200, text: json, bytes: json.bytes)
            }
            if (url.contains('name+%3D+%27mydoc%27')) {
                String json = '{"files":[{"id":"doc-1","name":"mydoc","mimeType":"application/vnd.google-apps.document"}]}'
                return new HttpFetcher.HttpResult(responseCode: 200, text: json, bytes: json.bytes)
            }
            if (url.contains('/files/file-1?alt=media')) {
                String body = '<h1>Hello from Drive</h1>'
                return new HttpFetcher.HttpResult(responseCode: 200, text: body, bytes: body.bytes)
            }
            if (url.contains('/files/file-2?alt=media')) {
                String body = 'nested note'
                return new HttpFetcher.HttpResult(responseCode: 200, text: body, bytes: body.bytes)
            }
            return new HttpFetcher.HttpResult(responseCode: 200, text: '{"files":[]}', bytes: '{"files":[]}'.bytes)
        }
        GoogleDriveService driveService = new GoogleDriveService(driveFetcher, 'root-folder-123', { 'test-token' })
        Javalin app = App.createApp(
                0,
                new NnfpService(driveFetcher),
                new SpreadService(driveFetcher),
                new NflPicksService(),
                new ProxyService(driveFetcher),
                new LegacyNnfpService(driveFetcher),
                new TemplateRenderer(),
                driveService
        ).start()
        int port = app.port()
        HttpClient client = HttpClient.newHttpClient()

        when:
        def okResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/public/hello.html")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def nestedResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/public/sub/note.txt")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def missingResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/public/missing.txt")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def docResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:${port}/public/mydoc")).GET().build(), HttpResponse.BodyHandlers.ofString())
        def traversalResp = driveService.fetchPublicFile('../secret.txt')
        def unconfiguredResp = new GoogleDriveService(driveFetcher, '', { 'test-token' }).fetchPublicFile('hello.html')

        then:
        okResp.statusCode() == 200
        okResp.body() == '<h1>Hello from Drive</h1>'
        okResp.headers().firstValue('content-type').get().startsWith('text/html')
        nestedResp.statusCode() == 200
        nestedResp.body() == 'nested note'
        missingResp.statusCode() == 404
        docResp.statusCode() == 415
        traversalResp.statusCode == 404
        unconfiguredResp.statusCode == 503

        cleanup:
        app?.stop()
    }
}
