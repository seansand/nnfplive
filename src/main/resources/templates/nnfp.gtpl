<% include '/WEB-INF/includes/header-beta.gtpl' %>
<%
   Integer year = (new Date() - 55).getAt(Calendar.YEAR)
   def p = java.util.regex.Pattern.compile("\\((\\d+)\\)");
   def m = p.matcher(request.picksTxt);
   if (m.find())
   {
      print('<header id="nnfpbetaheader" class="nnfp-header">')
      print('<div class="nnfp-title-group"><h1 class="nnfp-title">NNFP Live</h1><span class="week-badge" title="' + year + '">WEEK ' + m.group(1) + '</span></div>')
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
<div class="lower-grid">
   <section id="jsProjectionsGoHere" class="nnfp-section"></section>
   <section id="jsNflProjectionsGoHere" class="nnfp-section"></section>
</div>

<dialog id="infoDialog" class="info-dialog" aria-labelledby="infoDialogTitle">
   <div class="info-dialog-header">
      <h2 id="infoDialogTitle" class="info-dialog-title">Winning Percentage Projections</h2>
      <button type="button" class="info-close-btn" onclick="closeInfoDialog()" aria-label="Close">&times;</button>
   </div>
   <div class="info-dialog-body">
      <p>The teams and hovertext values to the right of each percentage projection indicate the team victories the player needs to win the NNFP week.</p>
      <p>The hovertext number is the difference in percentage, above the team's actual win percentage, in a player's total win set. The higher the number, the better that win is for the player.</p>
      <p>For example, if <strong>GB</strong> is playing <strong>MIN</strong>, the GB hovertext is <strong>+30%</strong>, and GB's current win percentage is 50%, GB wins in 80% of that player's possible NNFP victories&mdash;so that player should root for GB, not MIN.</p>
      <ul class="info-legend">
         <li><span class="km-pill is-clinch">&#36;&#36;</span><span>A win will clinch the week.</span></li>
         <li><span class="km-pill is-mustwin">MW</span><span>Must-win game to avoid elimination.</span></li>
      </ul>
   </div>
</dialog>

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
