package com.uwalumni.seansand.nnfp

import io.javalin.Javalin
import io.javalin.http.Context
import io.javalin.http.staticfiles.Location

class App {

    static Javalin createApp(
            int port = resolvePort(),
            NnfpService nnfpService = new NnfpService(),
            SpreadService spreadService = new SpreadService(),
            NflPicksService nflPicksService = new NflPicksService(),
            ProxyService proxyService = new ProxyService(),
            LegacyNnfpService legacyNnfpService = new LegacyNnfpService(),
            TemplateRenderer renderer = new TemplateRenderer(),
            GoogleDriveService googleDriveService = new GoogleDriveService()
    ) {
        return Javalin.create { config ->
            config.jetty.port = port
            config.staticFiles.add('/public', Location.CLASSPATH)

            def renderNnfp = { Context ctx ->
                RequestModel model = nnfpService.loadNnfp()
                ctx.html(renderer.render('nnfp.gtpl', model))
            }

            def renderSpread = { Context ctx ->
                int week = parseWeekParam(ctx)
                RequestModel model = spreadService.loadSpreads(week)
                ctx.html(renderer.render('spread.gtpl', model))
            }

            def renderNflPicks = { Context ctx ->
                RequestModel model = nflPicksService.loadNflPicks()
                ctx.html(renderer.render('nflpicks.gtpl', model))
            }

            def renderDatetime = { Context ctx ->
                RequestModel model = new RequestModel()
                model.setAttribute('datetime', new Date().toString())
                ctx.html(renderer.render('datetime.gtpl', model))
            }

            def renderWww = { Context ctx ->
                String filename = resolveFilename(ctx)
                ctx.html(proxyService.fetchWww(filename))
            }

            def renderDx = { Context ctx ->
                String filename = resolveFilename(ctx)
                ProxyService.DxResult result = proxyService.fetchDx(filename)
                ctx.contentType(result.contentType)
                ctx.result(result.bytes)
            }

            def renderPublic = { Context ctx ->
                String path = ctx.pathParam('path')
                GoogleDriveService.DriveFileResult result = googleDriveService.fetchPublicFile(path)
                ctx.status(result.statusCode)
                ctx.contentType(result.contentType)
                if (result.statusCode == 200) {
                    ctx.result(result.bytes)
                } else {
                    ctx.result(result.errorMessage ?: '')
                }
            }

            def renderClassic = { Context ctx ->
                LegacyNnfpService.LegacyResult res = legacyNnfpService.runScript('nnfpclassic.groovy')
                ctx.html(renderer.render(res.template, res.request))
            }

            def renderPredict = { Context ctx ->
                Map<String, String> params = [:]
                String reps = ctx.queryParam('reps')
                if (reps != null) {
                    params['reps'] = reps
                }
                LegacyNnfpService.LegacyResult res = legacyNnfpService.runScript('nnfppredict.groovy', params)
                ctx.html(renderer.render(res.template, res.request))
            }

            config.routes.get('/', renderNnfp)
            config.routes.get('/nnfp', renderNnfp)
            config.routes.get('/nnfp.groovy', renderNnfp)
            config.routes.get('/nnfpbeta.groovy', renderNnfp)

            config.routes.get('/spread', renderSpread)
            config.routes.get('/spreads', renderSpread)
            config.routes.get('/spread.groovy', renderSpread)
            config.routes.get('/spreads.groovy', renderSpread)

            config.routes.get('/nflpicks', renderNflPicks)
            config.routes.get('/nflpicks.groovy', renderNflPicks)

            config.routes.get('/datetime', renderDatetime)
            config.routes.get('/datetime.groovy', renderDatetime)

            config.routes.get('/www', renderWww)
            config.routes.get('/www/{filename}', renderWww)
            config.routes.get('/www.groovy', renderWww)
            config.routes.get('/w', renderWww)
            config.routes.get('/w/{filename}', renderWww)

            config.routes.get('/dx', renderDx)
            config.routes.get('/dx/{filename}', renderDx)
            config.routes.get('/newweb.groovy', renderDx)

            config.routes.get('/public/<path>', renderPublic)

            config.routes.get('/nnfpclassic', renderClassic)
            config.routes.get('/nnfpclassic.groovy', renderClassic)
            config.routes.get('/nnfppredict', renderPredict)
            config.routes.get('/nnfppredict.groovy', renderPredict)

            config.routes.get('/favicon.ico') { Context ctx ->
                ctx.redirect('/images/srsico.png')
            }
        }
    }

    static int resolvePort() {
        String envPort = System.getenv('PORT')
        return envPort ? Integer.parseInt(envPort) : 8080
    }

    static int parseWeekParam(Context ctx) {
        String explicitWeek = ctx.queryParam('week')
        if (explicitWeek) {
            return Integer.parseInt(explicitWeek)
        }
        Map<String, List<String>> qMap = ctx.queryParamMap()
        if (qMap.isEmpty()) {
            return 1
        }
        String firstKey = qMap.keySet().iterator().next()
        return Integer.parseInt(firstKey)
    }

    static String resolveFilename(Context ctx) {
        if (ctx.pathParamMap().containsKey('filename')) {
            return ctx.pathParam('filename')
        }
        return ctx.queryParam('filename') ?: ''
    }

    static void main(String[] args) {
        createApp().start()
    }
}
