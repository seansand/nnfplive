<% include '/WEB-INF/includes/header-beta.gtpl' %>
<%
   Integer year = (new Date() - 55).getAt(Calendar.YEAR)
   def p = java.util.regex.Pattern.compile("\\((\\d+)\\)");
   def m = p.matcher(request.picksTxt);
   if (m.find())
   {
      print('<header id="nnfpbetaheader" class="nnfp-header">')
      print('<div class="nnfp-title-group"><h1 class="nnfp-title">NNFP</h1><span class="week-badge" title="' + year + '">WEEK ' + m.group(1) + '</span></div>')
      print('<label class="refresh-toggle" title="Auto-refresh every 2 minutes"><input type="checkbox" onclick="toggleAutoRefresh(this);" id="reloadCB"><span class="refresh-slider"></span><span class="refresh-label">Auto-refresh</span></label>')
      print('</header>')
   }
%>

<section class="nnfp-card picks-card">
   <div id="picks" class="picks-scroll">
      <table class="picks-table">
<%
      boolean headerDone = false
      request.picksTxt.eachLine { String rawLine ->
         String trimmed = rawLine.trim()
         if (!trimmed || trimmed.contains('NNFP') || trimmed.startsWith('---')) {
            return
         }
         def tokens = trimmed.split(/\s+/)
         if (!headerDone && !trimmed.matches(/.*\d.*/)) {
            headerDone = true
            print('<thead><tr>')
            tokens.each { String player ->
               print("<th>${player}</th>")
            }
            print('</tr></thead><tbody>')
         } else {
            print('<tr>')
            for (int i = 0; i + 1 < tokens.length; i += 2) {
               String team = tokens[i]
               String pts = tokens[i + 1]
               print("<td data-team=\"${team}\"><span class=\"pick-cell\"><span class=\"pick-team\">${team}</span><span class=\"pick-pts\">${pts}</span></span></td>")
            }
            print('</tr>')
         }
      }
      if (headerDone) {
         print('</tbody>')
      }
%>
      </table>
   </div>
</section>

<section id="jsResultsGoHere" class="nnfp-section"></section>
<section id="jsProjectionsGoHere" class="nnfp-section"></section>
<section id="jsNflProjectionsGoHere" class="nnfp-section"></section>

<%
   import groovy.json.JsonBuilder
   def oddsBuilder = new JsonBuilder(request.oddsMap)
   def oppsBuilder = new JsonBuilder(request.oppsMap)
   def gridBuilder = new JsonBuilder(request.grid)
   def mflBuilder = new JsonBuilder(request.mfl)
   print('<div class="nondisplay" id="grid">' + gridBuilder.toString() + "</div>\n\n")
   print('<div class="nondisplay" id="odds">' + oddsBuilder.toString() + "</div>\n\n")
   print('<div class="nondisplay" id="opps">' + oppsBuilder.toString() + "</div>\n\n")
   print('<div class="nondisplay" id="mfl">' +  mflBuilder.toString() + "</div>\n")
   print('<div class="nondisplay" id="mflxml">' + request.mflXml + "</div>\n")
%>

</div></body></html>
