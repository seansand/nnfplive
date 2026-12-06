var reloading;

function checkReloading() 
{
    if (window.location.hash=="#autorefresh") {
        reloading=setTimeout("window.location.reload();", 120000);  //was 5 minutes, going to try 2 minutes instead
        document.getElementById("reloadCB").checked=true;
    }
}

function toggleAutoRefresh(cb) 
{
    if (cb.checked) {
        window.location.replace("#autorefresh");
        reloading=setTimeout("window.location.reload();", 120000);  //was 5 minutes, going to try 2 minutes instead
    } else {
        window.location.replace("#");
        clearTimeout(reloading);
    }
}

function onDocumentLoad()
{
   var oddsObj = JSON.parse(document.getElementById("odds").innerHTML);
   var oppsObj = JSON.parse(document.getElementById("opps").innerHTML);
   var gridObj = JSON.parse(document.getElementById("grid").innerHTML);
   var mflObj = JSON.parse(document.getElementById("mfl").innerHTML);  

   var resultsMap = getCurrentNflResults(mflObj);

   colorTheDocumentGrid(resultsMap, "winners", "pick-win");
   colorTheDocumentGrid(resultsMap, "losers", "pick-loss");
   colorTheDocumentGrid(resultsMap, "ties", "pick-tie");

   var projectedLosers = [];
   
   var playerScoreArray = 
      getNnfpWinner(gridObj, resultsMap.winners, resultsMap.losers, resultsMap.ties, projectedLosers);  

   displayCurrentScoresHorizontal(playerScoreArray, resultsMap.unknown);
   
   // Now do projections, if games are in progress
   
   var projections = getProjections(resultsMap, playerScoreArray, gridObj, oddsObj, mflObj, resultsMap.unknown);
   if (resultsMap.unknown.length > 0)
   {
      displayProjections(projections);
      displayKeyMatchups(projections, mflObj);
      trimOverflowingPills();
      $(window).resize(trimOverflowingPills);
   }     
   displayNflProjections(projections, mflObj, resultsMap);   // always display now.

   checkReloading(); 
   wirePillHover();
    
   $( ".projection" ).click(
       function() {
           alertInfo();
       }
    ); 
}

function replaceHyphens() {

   var line = jQuery(".matchup")[1];
   var orig = line.innerHTML;
   line.innerHTML = '<nobr>' + replaceAll(orig, "-", "&ndash;") + '</nobr>';  //non-breaking hyphens
   
}


function hasLowercase(str) {
    return str != str.toUpperCase();
}


function displayKeyMatchups(projections, mfl)
{
   var keyMatchupsArray = calculateKeyMatchups(projections, mfl);
   
         /* keyMatchup:
      
      {player: CHAD
       playerWins:  200
       order: ["GB", "DET", ...]
       GB : {teamWins=150, percent= 75, aboveAverage= 25, mustWin = false; clinches = false},
       DET : {teamWins=150, percent= 75, aboveAverage= 25, mustWin = false; clinches = false},
       }}}
               
      */
   
   var MAX_MATCHUP_DISPLAY = 7;   // was 10, then 9, now 7
   
   
   for (var i = 0; i < keyMatchupsArray.length; ++i)
   {
     
      var keyMatchup = keyMatchupsArray[i];
      var matchesLeft = keyMatchup.order.length;
      
      var html = "";
      
      for (var j = 0; j < Math.min(MAX_MATCHUP_DISPLAY, matchesLeft); ++j)   //display no more than 10
      {
         var teamName = keyMatchup.order[j];
         var teamObj = keyMatchup[teamName];
         var teamMfl = mfl && mfl[teamName];
         var liveClass = (teamMfl && teamMfl.remaining > 0 && teamMfl.remaining < 3600) ? " is-live" : "";

         if (teamObj.clinches)
         {
            html += "<span class='km-pill is-clinch" + liveClass + "' data-team='" + teamName + "' title='Clinches the week'>" + teamName + ":$$</span>";
         }
         if (teamObj.mustWin)
         {
            html += "<span class='km-pill is-mustwin" + liveClass + "' data-team='" + teamName + "' title='Must-win to avoid elimination'>" + teamName + ":MW</span>";
         }
         else if (!teamObj.clinches && teamObj.aboveAverage >= 10)
         {
            var tierClass = teamObj.aboveAverage >= 30 ? " is-high" : (teamObj.aboveAverage >= 20 ? " is-med" : "");
            html += "<span class='km-pill" + tierClass + liveClass + "' data-team='" + teamName + "' title='" + teamName + " +" + teamObj.aboveAverage + "%'>" + teamName + "</span>";
         }
      }

      // now replace HTML
      var target = document.getElementById(keyMatchup.player + "matchups");
      if (target) {
         target.innerHTML = html;
      }
   }
}

function setHighlightedGameCard(team)
{
   var cards = document.querySelectorAll("#jsNflProjectionsGoHere .nfl-card");
   for (var i = 0; i < cards.length; ++i)
   {
      var c = cards[i];
      var match = team && (c.getAttribute("ateamn") === team || c.getAttribute("hteamn") === team);
      if (match) {
         c.classList.add("is-highlighted");
      } else {
         c.classList.remove("is-highlighted");
      }
   }
}

function wirePillHover()
{
   var projEl = document.getElementById("jsProjectionsGoHere");
   if (!projEl || projEl.dataset.pillHoverWired) {
      return;
   }
   projEl.dataset.pillHoverWired = "1";
   projEl.addEventListener("mouseover", function(e) {
      var pill = e.target && e.target.closest ? e.target.closest(".km-pill") : null;
      if (pill) {
         setHighlightedGameCard(pill.getAttribute("data-team"));
      }
   });
   projEl.addEventListener("mouseout", function(e) {
      var pill = e.target && e.target.closest ? e.target.closest(".km-pill") : null;
      if (pill) {
         setHighlightedGameCard(null);
      }
   });
}

function trimOverflowingPills()
{
   $(".proj-matchups").each(function() {
      var box = this;
      var pills = box.querySelectorAll(".km-pill");
      for (var i = 0; i < pills.length; ++i) {
         pills[i].style.display = "";
      }
      var maxRight = box.getBoundingClientRect().right;
      for (var i = 0; i < pills.length; ++i) {
         if (pills[i].getBoundingClientRect().right > maxRight + 1) {
            pills[i].style.display = "none";
         }
      }
   });
}


function calculateKeyMatchups(projections, mfl)
{
   var keyMatchupsArray = []
   var totalWeight = projections.totalWeight || getReps();
   
   for (var player in projections)
   {
      if (hasLowercase(player))
         continue;
         
      var playerWinsObj = fetchKeyInArray(projections.playerWinsArray, player);
      var playerWins = getOnlyVal(playerWinsObj);
      var teamWinsMap = projections[player];
      
      /*want to generate an object, keyMatchupObj:
      
      {player: CHAD
       playerWins:  200
       order: ["GB", "DET", ...]
       GB : {teamWins=150, percent= 75, aboveAverage= 25, mustWin = false; clinches = false},
       DET : {teamWins=150, percent= 75, aboveAverage= 25, mustWin = false; clinches = false},
       }}}
               
      */
      
      var keyMatchupObj = {"player": player,
                           "playerWins": playerWins,
                           "order": []};
                           
      keyMatchupsArray[keyMatchupsArray.length] = keyMatchupObj;
      
      // {"GB": 210, "DET": 110...}
      
      for (var team in teamWinsMap)
      {
         var teamObj = {"teamWins": teamWinsMap[team],
                        "mustWin": Math.abs(teamWinsMap[team] - playerWins) < 1e-9,
                        "clinches" : false};
         teamObj.percent = Math.round(teamWinsMap[team] * 100 / playerWins);
         teamObj.aboveAverage = teamObj.percent - Math.round(projections.overallNflWinners[team] * 100 / totalWeight);
      
         //TODO should 3 be larger?  Prevents a team from being "mustwin" for everyone when it hits 98%
         if (teamObj.aboveAverage < 3)  
            teamObj.mustWin = false;
      
         keyMatchupObj[team] = teamObj;
         keyMatchupObj.order[keyMatchupObj.order.length] = team;
      }
      
   }
   
   if (keyMatchupsArray.length > 1)   //i.e. there is more than one player left
   {   
      // calculate clinches
     
      for (var team in projections.overallNflWinners)
      {
         //check to see if all but one player has the "mustWin" flag turned on for it.
         //If so, then that player should have the clinches flag turned on for it.
         
         var counter = 0;
         for (var i = 0; i < keyMatchupsArray.length; ++i)
         {
            //keyMatchupsArray[i] is undefined when the opp is a mustwin.
            if (keyMatchupsArray[i][team] == undefined)
            {
               keyMatchupsArray[i][team] = {"mustWin":false, "clinches":false};
            }
            
            if (keyMatchupsArray[i][team].mustWin)
               ++counter;
         }

         // turn on clinches flag         
         if (counter + 1 == keyMatchupsArray.length)
         {
            for (var i = 0; i < keyMatchupsArray.length; ++i)
            {
               if (keyMatchupsArray[i][team] != undefined &&   //undefined should never happen now.
                   keyMatchupsArray[i][team].mustWin == false)
                  keyMatchupsArray[i][mfl[team].opp].clinches = true;
            }
         }
      }
      
      // sort each players teams in order of "clinches", "mustWin", "aboveAverage".
      
      for (var i = 0; i < keyMatchupsArray.length; ++i)
      {
         keyMatchupsArray[i].order.sort( function(teamA, teamB) {

            var heuristicA = 0;
            var heuristicB = 0;
         
            if (keyMatchupsArray[i][teamA].clinches)
            {
               heuristicA = 1000;
            }
            if (keyMatchupsArray[i][teamB].clinches)
            {
               heuristicB = 1000;
            }
            if (keyMatchupsArray[i][teamA].mustWin)
            {
               heuristicA += 2000;
            }
            if (keyMatchupsArray[i][teamB].mustWin)
            {
               heuristicB += 2000;
            }
             
            heuristicA += keyMatchupsArray[i][teamA].aboveAverage;
            heuristicB += keyMatchupsArray[i][teamB].aboveAverage;
            
            return heuristicB - heuristicA;
         });
      }
   }
   
   return keyMatchupsArray;
}



function displayTimeRemaining(remaining, awayScore, homeScore, isOt)
{
   if (remaining == 3600 ||(remaining == 0 && awayScore == 0 && homeScore == 0))
   {
      return " ";
   }
   var retVal = "";
   if (!isOt && remaining > 2700)
      retVal += "1st";
   else if (!isOt && remaining > 1800)
      retVal += "2nd";
   else if (!isOt && remaining == 1800)
      retVal += "Half";
   else if (!isOt && remaining > 900)
      retVal += "3rd";
   else
   {
      var quarter = ((remaining - 1) % 900) + 1;
      
      if (remaining == 0) 
         quarter = 0;
      
      var minutes = Math.floor(quarter / 60);
      var seconds = quarter % 60;
      
      if (isOt)
         retVal += "OT ";
      retVal += minutes + ":";
      retVal += seconds < 10 ? "0" + seconds : seconds;
   }
   return retVal + " &nbsp;";
}

function displayNflScores(awayTeam, awayScore, homeTeam, homeScore, remaining, awayHasBall, homeHasBall)
{
   if (remaining == 3600 || (remaining == 0 && awayScore == 0 && homeScore == 0))
   {
      return awayTeam + " @ " + homeTeam;
   }
   var awayLabel = (awayHasBall ? "<span class='poss-dot' title='Possession'></span>" : "") + awayTeam;
   var homeLabel = (homeHasBall ? "<span class='poss-dot' title='Possession'></span>" : "") + homeTeam;
   return awayLabel + " " + awayScore + ", " + homeLabel + " " + homeScore;
}

function displayNflProjections(projections, mfl, resultsMap)
{
   var totalWeight = projections.totalWeight || getReps();
   var winners = projections.overallNflWinners;
   var nflStringArray = [];

   // display completed games - winners
   for (var i = 0, len = resultsMap.winners.length; i < len; i++)
   {
	 var team = resultsMap.winners[i];  
	 var home = (1 == mfl[team].home);
	 var homeTeam = home ? team : mfl[team].opp;
	 var awayTeam = home ? mfl[team].opp : team;
	 var homeScore = home ? mfl[team].score : mfl[team].oppScore;
	 var awayScore = home ? mfl[team].oppScore : mfl[team].score;
	 
	 var card = "<div class='nfl-card is-final' ateamn=" + awayTeam + " hteamn=" + homeTeam + " >" +
         "<div class='nfl-score'>" + displayNflScores(awayTeam, awayScore, homeTeam, homeScore, mfl[team].remaining) + "</div>" +
         "<div class='nfl-meta'>Final</div></div>";
 	 nflStringArray[nflStringArray.length] = card;
   }
   
   // display completed games - ties
   for (var i = 0, len = resultsMap.ties.length; i < len; i+=2)
   {
	 var team = resultsMap.ties[i];  
	 var home = (1 == mfl[team].home);
	 var homeTeam = home ? team : mfl[team].opp;
	 var awayTeam = home ? mfl[team].opp : team;
	 var homeScore = home ? mfl[team].score : mfl[team].oppScore;
	 var awayScore = home ? mfl[team].oppScore : mfl[team].score;
	 
	 var card = "<div class='nfl-card is-tie' ateamn=" + awayTeam + " hteamn=" + homeTeam + " >" +
         "<div class='nfl-score'>" + displayNflScores(awayTeam, awayScore, homeTeam, homeScore, mfl[team].remaining) + "</div>" +
         "<div class='nfl-meta'>Final/Tie</div></div>";
	 nflStringArray[nflStringArray.length] = card;
   }
   
   // display uncompleted games
   for (team in winners)
   {
      // Prefer ESPN's exact win probability; fall back to the simulated/computed percentage
      var teamPct = (typeof mfl[team].winProb === 'number') ? mfl[team].winProb : winners[team] / totalWeight;
      if (teamPct > 0.5 || (teamPct == 0.5 && mfl[team].home == 1))
      {
         var percentage = Math.round(100 * teamPct);
         var home = (1 == mfl[team].home);
         var homeTeam = home ? team : mfl[team].opp;
         var awayTeam = home ? mfl[team].opp : team;
         var homeScore = home ? mfl[team].score : mfl[team].oppScore;
         var awayScore = home ? mfl[team].oppScore : mfl[team].score;
         
         var isUpcoming = mfl[team].remaining >= 3600 || mfl[team].remaining <= 0;
         var stateClass = isUpcoming ? "is-upcoming" : "is-live";
         var clockText = displayTimeRemaining(mfl[team].remaining, awayScore, homeScore, !!mfl[team].ot).replace(/&nbsp;/g, "").trim();
         var metaText = (clockText ? clockText + " &middot; " : "") + team + " " + percentage + "%";

         var awayHasBall = !!(mfl[awayTeam] && mfl[awayTeam].hasBall);
         var homeHasBall = !!(mfl[homeTeam] && mfl[homeTeam].hasBall);

         var card = "<div class='nfl-card " + stateClass + "' ateamn=" + awayTeam + " hteamn=" + homeTeam + " >" +
            "<div class='nfl-score'>" + displayNflScores(awayTeam, awayScore, homeTeam, homeScore, mfl[team].remaining, awayHasBall, homeHasBall) + "</div>" +
            "<div class='nfl-meta'>" + metaText + "</div></div>";
         nflStringArray[nflStringArray.length] = card;
      }    
   }
   
   nflStringArray = sortInGridOrder(nflStringArray);
   
   var nflString = "<div class='nfl-grid'>" + nflStringArray.join("") + "</div>";
   document.getElementById('jsNflProjectionsGoHere').innerHTML = nflString;
}


/*
 * 
 nflStringArray: Array[16]
"<TD ateamn=DAL hteamn=WAS align=center bgcolor='#FFFFEE'><SPAN class='normalfont'><nobr>&nbsp;DAL 44, WAS 17 100%&nbs...
"<TD ateamn=NO hteamn=TB align=center bgcolor='#FFFFEE'><SPAN class='normalfont'><nobr>&nbsp;NO 23, TB 20&nbsp;</nobr>...
"<TD ateamn=STL hteamn=SEA align=center bgcolor='#E0E0E0'><SPAN class='normalfont'><nobr>&nbsp;STL @ SEA&nbsp;</nobr><BR><nobr>&nbsp; SEA 98%&nbsp;</nobr></SPAN></TD>"
*/

function sortInGridOrder(stringArray)
{
   var correctOrderString = getCorrectOrderFromBody();
  
   var newArray = [];
   
   var homeTeamRegex = /hteamn=([A-Z]+) /;
   var awayTeamRegex = /ateamn=([A-Z]+) /;
   
   var arrLen = stringArray.length;
   for (var i = 0; i < arrLen; ++i)
   {
      var str = stringArray[i];
      var hTeam = homeTeamRegex.exec(str)[1];  // group 1
      var aTeam = awayTeamRegex.exec(str)[1];  // group 1
      
      var mainIndex = findTeamIndex(correctOrderString, hTeam);
      if (mainIndex === -1)
         mainIndex = findTeamIndex(correctOrderString, aTeam);
      
      newArray.push(
         { 
           "hTeam" : hTeam,
           "aTeam" : aTeam,
           "str" : stringArray[i],
           "mainIndex" : mainIndex
         }
      )
   }
   
   // The correct order is the mainIndex order; sort by mainIndex
   
   newArray.sort(function(a, b){return a.mainIndex - b.mainIndex});  
   
   var retVal = [];
   for (var j = 0; j < arrLen; ++j)
   {
      retVal.push(newArray[j].str);
   }
   
   return retVal;
}

function findTeamIndex(correctOrderString, team)
{
   return correctOrderString.search(new RegExp("\\b" + team + "\\b"));
}

function getCorrectOrderFromBody()
{
   var picksEl = document.getElementById("picks");
   if (picksEl) {
      var tbody = typeof picksEl.querySelector === "function" ? picksEl.querySelector("tbody") : null;
      if (tbody) {
         return tbody.innerHTML;
      }
      var html = picksEl.innerHTML;
      var tbodyIdx = html.indexOf("<tbody");
      return tbodyIdx !== -1 ? html.slice(tbodyIdx) : html;
   }
   return document.body.innerHTML;
}


function alertInfo()
{
   var dialog = document.getElementById("infoDialog");
   if (dialog && typeof dialog.showModal === "function") {
      if (!dialog.dataset.backdropWired) {
         dialog.addEventListener("click", function(e) {
            if (e.target === dialog) {
               dialog.close();
            }
         });
         dialog.dataset.backdropWired = "1";
      }
      dialog.showModal();
      return;
   }
   alert("Winning percentage projections:\n\nThe teams and hovertext values to the right of each percentage projection are an indicator of the team victories " +
         "the player needs in order to win the NNFP week. The hovertext number " +
         "is the difference in percentage, above the team's actual win percentage, " +
         "in a player's total win set. The higher the number, the better " +
         "the win would be for the player.\n\n" +
         'For example, if GB is playing MIN and if the GB hovertext is "+30%", ' +
         "and GB's actual current win percentage is 50%, that means GB wins in 80% of that " +
         "player's possible NNFP victories. Thus that player should root for GB and not MIN.\n\n" +
         'The hovertext is replaced by:\n' +
         '  "$$" when a win will clinch the week.\n' +
         '  "MW" when the game is a must-win to avoid elimination.');
}

function closeInfoDialog()
{
   var dialog = document.getElementById("infoDialog");
   if (dialog && dialog.open) {
      dialog.close();
   }
}

function displayProjections(projections)
{
   var projectionString = "<div class='projections-card'>" +
      "<div class='section-header'><span class='section-title'>Win Projections</span>" +
      "<button type='button' class='info-btn' title='How projections work' onclick='alertInfo()'>?</button></div>" +
      "<div class='proj-list'>";
   var totalWeight = projections.totalWeight || getReps();
   
   $.map(projections.playerWinsArray, function(item) {
      var player = getOnlyKey(item);
      var wins = getOnlyVal(item);
      
      if (wins > 1e-9) {    // causes players with no wins to disappear
         var percentage = Math.round(100 * wins / totalWeight);
         projectionString += "<div class='proj-row projection' id='" + player + "proj'>" +
            "<div class='proj-summary'>" +
            "<span class='proj-player'>" + player + "</span>" +
            "<div class='proj-bar'><div class='proj-bar-fill' style='width:" + percentage + "%'></div></div>" +
            "<span class='proj-pct'>" + percentage + "%</span>" +
            "</div>" +
            "<div class='proj-matchups' id='" + player + "matchups'></div>" +
            "</div>";
      }
   });

   projectionString += "</div></div>";
   document.getElementById('jsProjectionsGoHere').innerHTML = projectionString;
}

var EXACT_GAME_LIMIT = 12;   // 2^12 = 4,096 outcomes: exact enumeration when <= 12 games remain

function normalCdf(z)
{
   // Abramowitz & Stegun 7.1.26 rational approximation (max error ~1.5e-7)
   var sign = z < 0 ? -1 : 1;
   var x = Math.abs(z) / Math.SQRT2;
   var t = 1.0 / (1.0 + 0.3275911 * x);
   var y = 1.0 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * Math.exp(-x * x);
   return 0.5 * (1.0 + sign * y);
}

function estimateGaussianWinProb(teamScore, oppScore, remaining, spread)
{
   if (spread === undefined) {
      spread = 0;
   }
   if (remaining == 0) {
      remaining = teamScore > 0 ? 900 : 3600;
   }
   if (remaining >= 3600) {
      return normalCdf((teamScore - oppScore - spread) / 13.86);
   }
   var TRIALS = 2000;
   var wins = 0;
   for (var t = 0; t < TRIALS; ++t) {
      var randomSpread = Math.nextGaussian() * 13.86;
      var adjustedGametimeSpread = (spread - randomSpread) * (remaining / 3600);
      adjustedGametimeSpread += ((3600 - remaining) / 3600) * Math.floor(Math.random() * 23 - 11);
      adjustedGametimeSpread += (Math.random() * 28 - 14) * (1 - Math.cos(2 * Math.PI * (3600 - remaining) / 3600));
      if (teamScore > oppScore + adjustedGametimeSpread) {
         ++wins;
      }
   }
   return wins / TRIALS;
}

function buildUnknownMatchups(odds, mfl, unknown)
{
   var matchups = [];
   var seen = {};
   for (var i = 0; i < unknown.length; ++i) {
      var team = unknown[i];
      if (seen[team]) continue;
      var opp = mfl[team].opp;
      seen[team] = true;
      seen[opp] = true;

      var winProb;
      if (typeof mfl[team].winProb === 'number') {
         winProb = mfl[team].winProb;
      } else if (typeof mfl[opp].winProb === 'number') {
         winProb = 1.0 - mfl[opp].winProb;
      } else {
         winProb = estimateGaussianWinProb(mfl[team].score, mfl[team].oppScore, mfl[team].remaining, odds[team]);
      }
      matchups.push({ team: team, opp: opp, winProb: winProb });
   }
   return matchups;
}

function getBasePlayerScores(grid, winners, losers, ties)
{
   var baseScores = {};
   for (var player in grid) {
      if (!grid.hasOwnProperty(player)) continue;
      var pts = 0.0;
      for (var team in grid[player]) {
         if (!grid[player].hasOwnProperty(team)) continue;
         if (arrayContains(team, losers)) {
            pts += parseInt(grid[player][team]);
         } else if (arrayContains(team, ties)) {
            pts += parseInt(grid[player][team]) / 2;
         }
      }
      baseScores[player] = pts;
   }
   return baseScores;
}

function recordOutcome(retVal, playerProjectedWinsArray, overallWinners, overallLosers,
                       grid, baseScores, outcomeWinners, outcomeLosers, weight)
{
   var lowestScore = Infinity;
   var tiedWinners = [];

   for (var player in baseScores) {
      if (!baseScores.hasOwnProperty(player)) continue;
      var score = baseScores[player];
      var picks = grid[player];
      for (var i = 0; i < outcomeLosers.length; ++i) {
         var loserTeam = outcomeLosers[i];
         if (picks[loserTeam] !== undefined) {
            score += parseInt(picks[loserTeam]);
         }
      }
      if (score < lowestScore) {
         lowestScore = score;
         tiedWinners = [player];
      } else if (score === lowestScore) {
         tiedWinners.push(player);
      }
   }

   for (var i = 0; i < outcomeWinners.length; ++i) {
      var wTeam = outcomeWinners[i];
      var lTeam = outcomeLosers[i];
      overallWinners[wTeam] = (overallWinners[wTeam] || 0) + weight;
      overallLosers[lTeam] = (overallLosers[lTeam] || 0) + weight;
   }

   var share = weight / tiedWinners.length;
   for (var t = 0; t < tiedWinners.length; ++t) {
      var pName = tiedWinners[t];
      incrementMapInArrayBy(pName, playerProjectedWinsArray, share);
      if (retVal[pName] === undefined) {
         retVal[pName] = {};
      }
      for (var j = 0; j < outcomeWinners.length; ++j) {
         var winTeam = outcomeWinners[j];
         retVal[pName][winTeam] = (retVal[pName][winTeam] || 0) + share;
      }
   }
}

function getProjections(resultsMap, playerScoreArrayIn, grid, odds, mfl, unknownArray)
{
   var overallWinners = {};
   var overallLosers = {};
   var playerProjectedWinsArray = [];    //[{"SEAN": 0}, {"RAJIV" : 0}]
      
   var gridKeys = $.map(grid, function(v,k) {return k;});   
     
   $.map(gridKeys, function(player) {  
      var pair = {};
      pair[player] = 0;
      playerProjectedWinsArray[playerProjectedWinsArray.length] = pair;
   });   
      
   var retVal = {};
   var matchups = buildUnknownMatchups(odds, mfl, unknownArray);
   var baseScores = getBasePlayerScores(grid, resultsMap.winners, resultsMap.losers, resultsMap.ties);
   var gameCount = matchups.length;

   if (gameCount <= EXACT_GAME_LIMIT)
   {
      var totalOutcomes = 1 << gameCount;
      for (var mask = 0; mask < totalOutcomes; ++mask)
      {
         var outcomeProb = 1.0;
         var outcomeWinners = [];
         var outcomeLosers = [];
         for (var g = 0; g < gameCount; ++g)
         {
            var m = matchups[g];
            if ((mask & (1 << g)) !== 0) {
               outcomeProb *= m.winProb;
               outcomeWinners.push(m.team);
               outcomeLosers.push(m.opp);
            } else {
               outcomeProb *= (1.0 - m.winProb);
               outcomeWinners.push(m.opp);
               outcomeLosers.push(m.team);
            }
            if (outcomeProb === 0) break;
         }
         if (outcomeProb > 0) {
            recordOutcome(retVal, playerProjectedWinsArray, overallWinners, overallLosers,
                          grid, baseScores, outcomeWinners, outcomeLosers, outcomeProb);
         }
      }
      retVal.totalWeight = 1.0;
   }
   else
   {
      var reps = getReps();
      for (var i = 0; i < reps; ++i)
      {
         var outcomeWinners = [];
         var outcomeLosers = [];
         for (var g = 0; g < gameCount; ++g)
         {
            var m = matchups[g];
            if (Math.random() < m.winProb) {
               outcomeWinners.push(m.team);
               outcomeLosers.push(m.opp);
            } else {
               outcomeWinners.push(m.opp);
               outcomeLosers.push(m.team);
            }
         }
         recordOutcome(retVal, playerProjectedWinsArray, overallWinners, overallLosers,
                       grid, baseScores, outcomeWinners, outcomeLosers, 1);
      }
      retVal.totalWeight = reps;
   }
     
   shuffle(playerProjectedWinsArray);  // must do this before calling sortByValFunctionRandom
   playerProjectedWinsArray.sort(sortByValFunctionRandom);
   playerProjectedWinsArray.reverse();
   
   retVal.playerWinsArray = playerProjectedWinsArray;
   retVal.overallNflWinners = overallWinners;
   retVal.overallNflLosers = overallLosers;

   return retVal;
   
}

function incrementMapInArray(key, array)  //[{"SEAN": 0}, {"RAJIV" : 0}]
{
   incrementMapInArrayBy(key, array, 1);
}

function incrementMapInArrayBy(key, array, amount)
{
   $.map(array, function(item) {
      if (getOnlyKey(item) == key)
      {
         item[key] = item[key] + amount;
      }
   });
}


function displayCurrentSums(playerScoreArray, unknownTeams)
{

   var nameLine = jQuery(".matchup").first().html();
   var lastLine = jQuery(".matchup").last().html();
   
   var nameArray = nameLine.split("&nbsp;")
   var nameOnly = [];
   $.map(nameArray, function(item) {
      if (item != "")
         nameOnly[nameOnly.length] = item;
   });

   var scoreLine = "<BR><B>";

   for (var j = 0; j < nameOnly.length; ++j)   
   {
      var arrayItem = fetchKeyInArray(playerScoreArray, nameOnly[j]);
      
      scoreLine += "&nbsp;&nbsp;" + make4Front("" + getOnlyVal(arrayItem)) + "&nbsp;&nbsp;";
   }
   
   scoreLine += "</B><span style='font-size:18'>&nbsp;</span>";
   
   jQuery(".matchup").last().html(lastLine + scoreLine);
}

/**
 * Old vertical way of doing scores, not used 
 */

function displayCurrentScoresOLD(playerScoreArray, unknownTeams)
{
   var resultsString = "<P><NOBR><SPAN class='normalfont'>";

   if (unknownTeams.length == 0)
      resultsString += "Results complete.";
   else if (unknownTeams.length == 2) {
      resultsString += 'One game not yet determined. ';
      resultsString += '&nbsp;Auto-refresh: <input type="checkbox" onclick="toggleAutoRefresh(this);" id="reloadCB">';
   }
   else {
      resultsString += (unknownTeams.length / 2) + ' games not yet determined. ';
      resultsString += '&nbsp;Auto-refresh: <input type="checkbox" onclick="toggleAutoRefresh(this);" id="reloadCB">';
   }
     
   if (true)                         //always display     
   //if (unknownTeams.length == 0)   //only display this when finished
   {
      resultsString += "</SPAN></NOBR><BR><BR>";   
      $.map(playerScoreArray, function(playerScorePair) {
         resultsString += "<NOBR><SPAN CLASS='normalfont'>" + getOnlyKey(playerScorePair) + ": <B>" + getOnlyVal(playerScorePair) + "</B></SPAN><span class='bigfont'>&nbsp;</span></NOBR><BR>";
      });
   }
   
   resultsString += "</P>",
   
   document.getElementById('jsResultsGoHere').innerHTML = resultsString;
}

function displayCurrentScoresHorizontalOLD(playerScoreArray, unknownTeams)
{
   var resultsString = "<P><NOBR><SPAN class='normalfont'>";

   if (unknownTeams.length == 0)
      resultsString += "Results complete.";
   else if (unknownTeams.length == 2) {
      resultsString += 'One game not yet determined. ';
      resultsString += '<a href="javascript:alertInfo();"><img class="projection" height=12 width=12 alt="info" src="img/info.png" /></a>&nbsp;';
      resultsString += '&nbsp;Auto-refresh: <input type="checkbox" onclick="toggleAutoRefresh(this);" id="reloadCB">';
   }
   else {
      resultsString += (unknownTeams.length / 2) + ' games not yet determined. ';
      resultsString += '<a href="javascript:alertInfo();"><img class="projection" height=12 width=12 alt="info" src="img/info.png" /></a>&nbsp;';
      resultsString += '&nbsp;Auto-refresh: <input type="checkbox" onclick="toggleAutoRefresh(this);" id="reloadCB">';
   }
   
   resultsString += "<P><TABLE class='result'><TR>";
   
   var winnerScore = -1;
   if (unknownTeams.length === 0) {  // games are done, find lowest (best) score
      var winner = playerScoreArray.reduce(function (lowestPair, pair) {
         return (getOnlyVal(lowestPair) || 9999) < getOnlyVal(pair) ? lowestPair : pair;}, {});
      winnerScore = getOnlyVal(winner);     // 9999 is a bug
   }
   
   $.map(playerScoreArray, function(playerScorePair) {
      if (getOnlyVal(playerScorePair) === winnerScore)
         resultsString += '<TD BGCOLOR="#AAFFAA" ';
      else 
         resultsString += '<TD BGCOLOR=WHITE ';
       
      resultsString += "ALIGN=CENTER><SPAN CLASS='normalfont'>" + getOnlyKey(playerScorePair) + "<BR><B>" + getOnlyVal(playerScorePair) + "</B></SPAN></TD>"    
   });
   
   resultsString += "</TR></TABLE>";
   
   resultsString += "</P>",
   
   document.getElementById('jsResultsGoHere').innerHTML = resultsString;

}

function displayCurrentScoresHorizontal(playerScoreArray, unknownTeams)
{
   var resultsString = "<div class='score-strip'>";
   
   var winnerScore = -1;
   if (unknownTeams.length === 0) {  // games are done, find lowest (best) score
      var winner = playerScoreArray.reduce(function (lowestPair, pair) {
         return getOnlyVal(lowestPair) < getOnlyVal(pair) ? lowestPair : pair;}, {});
      winnerScore = getOnlyVal(winner);   // 2022-11 fix was here
   }
   
   $.map(playerScoreArray, function(playerScorePair) {
      var isLeader = getOnlyVal(playerScorePair) === winnerScore;
      resultsString += "<div class='score-card" + (isLeader ? " is-leader" : "") + "'>" +
         "<div class='score-player'>" + getOnlyKey(playerScorePair) + "</div>" +
         "<div class='score-value'>" + getOnlyVal(playerScorePair) + "</div>" +
         "</div>";
   });
   
   resultsString += "</div>";
   document.getElementById('jsResultsGoHere').innerHTML = resultsString;
}

// function in: unknown, grid, returns array of random losers
function getProjection(odds, mfl, unknown, overallWinnerCountMap, overallLoserCountMap)
{
   var projectedLosers = [];
   var projectedWinners= [];

   var i = 0;
   while(unknown.length > projectedLosers.length + projectedWinners.length)
   {
      var team = unknown[i];
      if (!arrayContains(team, projectedLosers) &&
         (!arrayContains(team, projectedWinners)))
      {
         var opp = mfl[team].opp;
         var teamScore = mfl[team].score;
         var oppScore = mfl[team].oppScore;
         var remaining = mfl[team].remaining;
         var spread = odds[team]
         var winProb = mfl[team].winProb;   // ESPN live win probability for this team (0..1), if present
         var teamIsWinner;

         if (typeof winProb === 'number')
         {
            // ESPN already gives each team's chance of winning; no need to simulate it
            teamIsWinner = Math.random() < winProb;
         }
         else
         {
         // No ESPN probability: project from spread, score, and time remaining (Gaussian model)

         if (spread === undefined)  //this happens when the odds are missing...assume 50/50 then
         {
            spread = 0;
         }
         
         if (remaining == 0)     //fix a bug where remaining is erroneously 0.
         {                       //if remaining is really, we should not be in here.
            if (teamScore > 0)
               remaining = 900;  //OT
            else
               remaining = 3600;
         }

         
         // game = 3600 seconds -  The more negative spread is, the better your odds
         
         var randomSpread = Math.nextGaussian() * 13.86;
         var adjustedGametimeSpread = (spread - randomSpread) * (remaining / 3600);
         
         if (remaining < 3600 && remaining > 0)   // if game is in progress at all
         {
            // For games in progress, adjust Gametime spread by a random number between -11 and 11
            // This spread should start at 0 but end with the (-11..11) spread   (23 - 11)
            
            adjustedGametimeSpread += 
               ((3600 - remaining) / 3600) * Math.floor(Math.random() * 23 - 11);
               
            // Also adjust spread by a random number that starts at 0 and ends in 0,
            // But peaks at halftime (at 28, +/- four touchdowns).  This will help
            // prevent teams from being called 100% at halftime (unless really far ahead).
            // Adjust the 28 - 14 numbers (the random multiplier) to be higher to make everything more even.
            // The first number, 28, is the max score to increase at halftime.  Subtracting 14 makes it even for both teams.            
            
            adjustedGametimeSpread += (Math.random() * 28 - 14) *       
               (1 - Math.cos(2 * Math.PI * (3600 - remaining) / 3600));            
               
         }
         
         
         teamIsWinner = teamScore > oppScore + adjustedGametimeSpread;
         }  // end Gaussian projection
         
         if (teamIsWinner)
         {
            projectedWinners[projectedWinners.length] = team;
            projectedLosers[projectedLosers.length] = opp;
            mapCounter(overallWinnerCountMap, team);
            mapCounter(overallLoserCountMap, opp);
         }
         else
         {
            projectedWinners[projectedWinners.length] = opp;
            projectedLosers[projectedLosers.length] = team;
            mapCounter(overallWinnerCountMap, opp);
            mapCounter(overallLoserCountMap, team);
         }
      }
      ++i;
   } 
     
   var retVal = {};
   retVal.projectedWinners = projectedWinners;   
   retVal.projectedLosers = projectedLosers;
     
   return retVal;
}


// function in: winners, losers, ties, projection:  returns Array containing Pairs of scores for everyone
// if projection is empty, then it returns the real nnfpwinner.

function getNnfpWinner(grid, winners, losers, ties, projectedLosers)
{
   var playerScoreArray = [];

   var gridKeys = $.map(grid, function(v,k) {return k;});   
     
   $.map(gridKeys, function(player) {  
   //$.map(Object.keys(grid), function(player) {
   //Object.keys(grid).map(function(player) {
      var pair = {};
      pair[player] = 0.0;
      playerScoreArray[playerScoreArray.length] = pair;
      
      for (team in grid[player])
      {
         if (arrayContains(team, losers))   ////this should be (team, losers)
         {
            pair[player] += parseInt(grid[player][team]);
         }
         else if (arrayContains(team, ties))
         {
            pair[player] += parseInt(grid[player][team]) / 2;
         }
         
         // include projection
         if (arrayContains(team, projectedLosers))
         {
            pair[player] += parseInt(grid[player][team]);
         }
      }
      
   });

   //to get nnfpWinner = getOnlyKey(playerScoreArray[0]);
   
   shuffle(playerScoreArray);  // must do this before calling sortByValFunctionRandom
   playerScoreArray.sort(sortByValFunctionRandom);
   return playerScoreArray;
}


function colorTheDocumentGrid(resultsMap, array, cssClass)
{
   $.map(resultsMap[array], function(teamName) {
      $('#picks td[data-team="' + teamName + '"]').addClass(cssClass);
   });
}

function getReps()
{
   var reps = getUrlParameter('reps');
   reps = parseInt(reps);
   if (reps == undefined || isNaN(reps))
   {
      reps = 5000;  // halving reps to reduce cost
   }
   if (reps < 10 || reps > 100000)
   {
      reps = 5000;
   }
   return reps
}

// function in: mfl, returns map of four arrays: of winners, losers, ties, unknown1, unknown2
function getCurrentNflResults(mfl)
{
   var retMap = {"winners": [],
                 "losers": [],
                 "ties": [],
                 "unknown" : []}
   
   for (team in mfl)
   {
      if (mfl[team].remaining == 0)
      {
         if (mfl[team].score == 0 && mfl[team].oppScore == 0)
         {
            retMap.unknown[retMap.unknown.length] = team   
         }
         // this fixes the bug at beginning of games where score is 0,0 but remaining is also 0
         
         else if (mfl[team].score > mfl[team].oppScore)
         {
            retMap.winners[retMap.winners.length] = team;
         }        
         else if (mfl[team].score < mfl[team].oppScore)
         {
            retMap.losers[retMap.losers.length] = team;
         }   
         else 
         {
            retMap.ties[retMap.ties.length] = team;
         }          

      }
      else 
      {
         retMap.unknown[retMap.unknown.length] = team       
      }
   }
                
   return retMap;                
}


function getUrlParameter(sParam)
{
    var sPageURL = window.location.search.substring(1);
    var sURLVariables = sPageURL.split('&');
    for (var i = 0; i < sURLVariables.length; i++) 
    {
        var sParameterName = sURLVariables[i].split('=');
        if (sParameterName[0] == sParam) 
        {
            return sParameterName[1];
        }
    }
}


function homePercentage(homePointSpread)
{
   var TRIALS = 5000;   //1500000
   var winCount = 0; 

   for (var i = 0; i < TRIALS; ++i)
   {
      var a = Math.nextGaussian() * 13.86 + homePointSpread
      if (a < 0.0)
         ++winCount      
   }

   return Math.round(100 * winCount / TRIALS)

}

