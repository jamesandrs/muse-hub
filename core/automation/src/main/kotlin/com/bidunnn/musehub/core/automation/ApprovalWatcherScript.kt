package com.bidunnn.musehub.core.automation

object ApprovalWatcherScript {
    fun build(isWatched: Boolean, accountId: String = ""): String {
        val accountSalt = accountId.replace("\\", "\\\\").replace("\"", "\\\"")
        val denyPattern = ApprovalTextRules.DENY_PATTERN
        val alwaysRecipPattern = ApprovalTextRules.ALWAYS_RECIPIENT_PATTERN
        val alwaysPattern = ApprovalTextRules.ALWAYS_PATTERN
        val allowOncePattern = ApprovalTextRules.ALLOW_ONCE_PATTERN
        val allowAlwaysPattern = ApprovalTextRules.ALLOW_ALWAYS_PATTERN
        val allowPattern = ApprovalTextRules.ALLOW_PATTERN
        val actionAllowPattern = ApprovalTextRules.ACTION_ALLOW_PATTERN
        val navActionPattern = ApprovalTextRules.NAV_ACTION_PATTERN
        val readVerbs = ApprovalTextRules.jsArray(ApprovalTextRules.READ_VERBS)
        val writeVerbs = ApprovalTextRules.jsArray(ApprovalTextRules.WRITE_VERBS)
        val serviceNouns = ApprovalTextRules.jsArray(ApprovalTextRules.SERVICE_NOUNS)
        val watchedStartup = if (isWatched) "window.__mhSetWatched(true);" else ""
        return """(function(){
if(window.__mhWatcher)return;window.__mhWatcher=true;
var Q=String.fromCharCode(34);
var CARD='[data-testid="hatch-inline-approval-card"]';
var DIALOG='[role="dialog"], [role="alertdialog"], [data-testid*="approval"]:not([data-testid="hatch-inline-approval-card"])';
var PRIM='[data-hatch-approval-primary-action]';
var DENY_RE=/$denyPattern/i;
var ALWAYS_RECIP_RE=/$alwaysRecipPattern/i;
var ALWAYS_RE=/$alwaysPattern/i;
var ALLOW_ONCE_RE=/$allowOncePattern/i;
var ALLOW_ALWAYS_RE=/$allowAlwaysPattern/i;
var ALLOW_RE=/$allowPattern/i;
var ACTION_ALLOW=/$actionAllowPattern/i;
var NAV_ACTION=/$navActionPattern/i;
var READ_VERBS=$readVerbs;
var WRITE_VERBS=$writeVerbs;
var SERVICE_NOUNS=$serviceNouns;
var PAY_RE=/(stripe|checkout|purchase|payment|billing|credit card|pay now|[\u0024€£¥]\s?\d)/i;
var DEL_RE=/(permanently delete|permanent delete|delete account|delete repository|delete s3 bucket|drop database|wipe all|irreversible|cannot be undone|destroy)/i;
var BACKGROUND_SURFACE_SELECTOR='[data-hatch-background-approval-surface="true"]';
var DRAWER_NAV_SELECTOR='nav,aside,[data-sidebar],[role="navigation"],[data-testid*="drawer"],[data-testid*="sidebar"],[data-testid="hatch-thread-row"],a[href*="/thread/"]';
var PENDING_CONTEXT_RE=/\b(Needs review|Needs approval|Waiting for approval|Passing review request|Review request|Needs your review|perlu ditinjau|tinjau)\b/i;
var REVIEW_CONTROL_RE=/^\s*(Review|Needs review|Needs approval|Waiting for approval|Passing review request)\s*$/i;
var RESOLVED_HISTORY_RE=/\b(allowed|denied|approved|rejected)\b.{0,48}?\b(\d+\s*[mhd]\s*ago|just now)\b/i;
var APPROVALS_TAB_RE=/^\s*(Approvals?|Approval)\s*$/i;
var NON_APPROVAL_TAB_RE=/^\s*(Today|1 scheduled task|Scheduled|Activity|Approvals history)\s*$/i;
var LABELS=["action","account","branch or ref","repository owner","repository","file path","commit","perpage"];
var ACCOUNT_SALT="$accountSalt";
window.__mhSetWatched=function(enabled){window.__mhWatched=!!enabled;};
$watchedStartup
function containsWord(lower,needle){var from=0;while(true){var pos=lower.indexOf(needle,from);if(pos<0)return false;var end=pos+needle.length;var beforeOk=pos===0||!/[a-z0-9]/.test(lower.charAt(pos-1));var afterOk=end>=lower.length||!/[a-z0-9]/.test(lower.charAt(end));if(beforeOk&&afterOk)return true;from=pos+1;}}
function isConnectorRead(t){var lower=(t||"").toLowerCase();var r=false;for(var i=0;i<READ_VERBS.length;i++){if(containsWord(lower,READ_VERBS[i])){r=true;break;}}if(!r)return false;var s=false;for(var j=0;j<SERVICE_NOUNS.length;j++){if(containsWord(lower,SERVICE_NOUNS[j])){s=true;break;}}if(!s)return false;for(var k=0;k<WRITE_VERBS.length;k++){if(containsWord(lower,WRITE_VERBS[k]))return false;}return true;}
function allowRank(t){if(!t||t.length>40)return -1;if(ALLOW_ONCE_RE.test(t))return 0;if(ALLOW_ALWAYS_RE.test(t))return 3;if(ALLOW_RE.test(t))return 1;if(/^(details?|more|learn more|detail|selengkapnya)\b/.test(t))return -1;if(/^(view|see|show|open|read|check|lihat|buka|baca|cek|periksa|tampilkan)\s+(details?|more|detail|selengkapnya|all|semua)\b/.test(t))return -1;if(NAV_ACTION.test(t))return 4;if(ACTION_ALLOW.test(t))return 2;return -1;}
function catOf(t){if(PAY_RE.test(t))return "CHECKOUT";if(DEL_RE.test(t))return "PERMANENT_DELETE";if(isConnectorRead(t))return "CONNECTOR_READ";if(/upload|unggah/i.test(t))return "UPLOAD";if(/browse|visit|open/i.test(t))return "BROWSE";return "ACTION";}
function isInsideDrawerOrNav(el){
  try{return !!(el&&el.closest&&el.closest(DRAWER_NAV_SELECTOR));}catch(e){return false;}
}
function inViewport(el){
  try{var r=el.getBoundingClientRect();return r.width>0&&r.height>0&&r.bottom>0&&r.right>0&&r.top<window.innerHeight&&r.left<window.innerWidth;}catch(e){return true;}
}
function isSafeOpener(el){
  if(!(el&&isElClickable(el)&&!isInsideDrawerOrNav(el)&&inViewport(el)))return false;
  try{var card=el.closest&&el.closest(CARD);if(card&&isResolvedHistory(card))return false;}catch(e){}
  return true;
}
function normText(t){return (t||"").replace(/\s+/g," ").trim().toLowerCase();}
function isResolvedHistory(el){
  if(!el)return false;
  var t=txtOf(el);
  return RESOLVED_HISTORY_RE.test(t)&&!hasAllow(el)&&!hasKind(el,"DENY");
}
function isElClickable(el){
  if(!el||!el.isConnected)return false;
  if(el.disabled===true)return false;
  try{if(el.getAttribute&&el.getAttribute("aria-disabled")==="true")return false;}catch(e){}
  try{if(el.closest&&el.closest("[inert],[aria-hidden='true']"))return false;}catch(e){}
  var vis=false;
  try{vis=(typeof el.checkVisibility==="function")?el.checkVisibility({checkVisibilityCSS:true}):(el.getClientRects().length>0);}catch(e){vis=el.getClientRects().length>0;}
  if(!vis)return false;
  try{var cs=window.getComputedStyle(el);if(cs&&cs.pointerEvents==="none")return false;}catch(e){}
  return true;
}
function fireClick(el){
  if(!el||!el.isConnected)return false;
  try{el.scrollIntoView({block:"nearest"});}catch(e){}
  try{if(typeof el.focus==="function")el.focus({preventScroll:true});}catch(e){}
  var r=null;try{r=el.getBoundingClientRect();}catch(e){}
  var cx=r?Math.round(r.left+r.width/2):0;var cy=r?Math.round(r.top+r.height/2):0;
  var opts={bubbles:true,cancelable:true,view:window,clientX:cx,clientY:cy,button:0,buttons:1,pointerType:"mouse",isPrimary:true};
  var hasPointer=(typeof PointerEvent==="function");
  var seq=[["pointerdown",hasPointer],["mousedown",false],["pointerup",hasPointer],["mouseup",false]];
  for(var i=0;i<seq.length;i++){
    try{var ev;if(seq[i][1]){ev=new PointerEvent(seq[i][0],opts);}else{ev=new MouseEvent(seq[i][0],opts);}el.dispatchEvent(ev);}catch(e){}
  }
  try{el.click();return true;}catch(e){return false;}
}
function txtOf(el){return (((el&&(el.innerText||el.textContent))||"")+"").trim();}
function normLabel(t){return (t||"").replace(/:+\s*$/,"").trim().toLowerCase();}
function readFields(root){
  var fields={};
  var els=root.querySelectorAll("*");
  for(var i=0;i<els.length;i++){
    var el=els[i];
    if(el.children&&el.children.length>0)continue;
    var raw=txtOf(el);
    if(!raw||raw.length>64)continue;
    var label=normLabel(raw);
    var inlineValue="";
    var colon=raw.indexOf(":");
    if(colon>=0){label=normLabel(raw.slice(0,colon));inlineValue=raw.slice(colon+1).trim();}
    if(label === "content") continue;
    if(LABELS.indexOf(label)<0)continue;
    if(fields[label])continue;
    var value=inlineValue;
    if(!value){var ns=el.nextElementSibling;if(ns){value=txtOf(ns);}}
    if(!value&&el.parentElement){
      var row=el.parentElement;
      var kids=row.children;
      if(kids&&kids.length>=2){for(var k=0;k<kids.length;k++){if(kids[k]!==el){var t=txtOf(kids[k]);if(t){value=t;break;}}}}
    }
    if(value){fields[label]=value.slice(0,240);}
  }
  return fields;
}
function repoOf(fields){
  var owner=(fields["repository owner"]||"").trim();
  var repoRaw=(fields["repository"]||"").trim();
  if(owner&&repoRaw){return repoRaw.indexOf(owner+"/")===0?repoRaw:owner+"/"+repoRaw;}
  return repoRaw||"";
}
function safeSummary(fields){
  var vals=[(fields["action"]||"").trim(),repoOf(fields),(fields["branch or ref"]||"").trim(),(fields["file path"]||"").trim()];
  var parts=[];
  for(var i=0;i<vals.length;i++){if(vals[i])parts.push(vals[i]);}
  return parts.join(" · ");
}
function noContentText(el){
  var t=txtOf(el).replace(/\bcontent\s*:\s*[^\n]*/ig,"");
  return t.slice(0,120);
}
function hasClickableDescendant(el){
  try{var b=el.querySelector&&el.querySelector("button,[role=button],[role=menuitem]");return !!(b&&b!==el&&isElClickable(b));}catch(e){return false;}
}
function btnMap(card){
  var out=[];
  var seenEls=[];
  function add(kind,el){
    if(!el||!isElClickable(el))return;
    for(var s=0;s<seenEls.length;s++){if(seenEls[s]===el)return;}
    seenEls.push(el);
    out.push({k:kind,el:el});
  }
  var p=card.querySelector(PRIM);
  if(p)add("ALLOW_ONCE",p);
  var els=card.querySelectorAll("button,[role=button],[role=menuitem],div[tabindex],span[tabindex],div,span");
  for(var i=0;i<els.length;i++){
    var el=els[i];
    var tag=el.tagName;
    if((tag==="DIV"||tag==="SPAN")&&el.children.length>2)continue;
    if(tag==="DIV"||tag==="SPAN"){var cs=null;try{cs=window.getComputedStyle(el);}catch(e){}if(!el.hasAttribute("tabindex")&&el.getAttribute("role")!=="button"&&(!cs||cs.cursor!=="pointer"))continue;}
    if((tag==="DIV"||tag==="SPAN")&&hasClickableDescendant(el))continue;
    var tx=txtOf(el)||((el.getAttribute&&el.getAttribute("aria-label"))||"");
    if(!tx||tx.length>48)continue;
    if(DENY_RE.test(tx))add("DENY",el);
    else if(ALWAYS_RECIP_RE.test(tx))add("ALWAYS_RECIPIENT",el);
    else if(ALLOW_ALWAYS_RE.test(tx))add("ALWAYS_ALLOW",el);
    else if(ALLOW_ONCE_RE.test(tx))add("ALLOW_ONCE",el);
    else if(allowRank(tx)>=0)add("ALLOW_ONCE",el);
  }
  return out;
}
function pickButtons(card,btnKind){
  var ms=btnMap(card);
  var out=[];
  for(var i=0;i<ms.length;i++){if(ms[i].k===btnKind)out.push(ms[i].el);}
  if(btnKind!=="DENY"){
    for(var j=0;j<ms.length;j++){
      var k=ms[j].k;
      if((k==="ALLOW_ONCE"||k==="ALWAYS_ALLOW"||k==="ALWAYS_RECIPIENT")&&out.indexOf(ms[j].el)<0)out.push(ms[j].el);
    }
  }
  return out;
}
function pickButton(card,btnKind){
  var all=pickButtons(card,btnKind);
  return all.length?all[0]:null;
}
function btnLabels(bs){
  var labels={};
  for(var i=0;i<bs.length;i++){
    var k=bs[i].k;
    if(!labels[k]){labels[k]=(txtOf(bs[i].el)||k).slice(0,40);}
  }
  return labels;
}
function fnv1a(str){var h=0x811c9dc5;for(var i=0;i<str.length;i++){h^=str.charCodeAt(i);h=(h*0x01000193)>>>0;}return ("00000000"+h.toString(16)).slice(-8);}
function isStableId(id){return !!id&&!/^(radix|headlessui|:r|rc_|react-aria)/.test(id);}
function idFor(el,strategy,fields,cat,btns){
  var explicit=el.getAttribute("data-approval-id")||el.getAttribute("data-maa-approval-id")||el.getAttribute("data-hatch-approval-id")||(isStableId(el.id)?el.id:"");
  if(explicit)return explicit;
  var base=[ACCOUNT_SALT,strategy,(fields["action"]||"").trim(),repoOf(fields),(fields["branch or ref"]||"").trim(),(fields["file path"]||"").trim(),cat,btns.slice().sort().join(",")].join("|");
  return "fp_"+fnv1a(base);
}
function hasKind(scope,kind){var ms=btnMap(scope);for(var i=0;i<ms.length;i++){if(ms[i].k===kind)return true;}return false;}
function hasAllow(scope){var ms=btnMap(scope);for(var i=0;i<ms.length;i++){var k=ms[i].k;if(k==="ALLOW_ONCE"||k==="ALWAYS_ALLOW"||k==="ALWAYS_RECIPIENT")return true;}return false;}
function candidates(){
  var out=[];
  function add(el,strategy){
    if(!el)return;
    for(var i=0;i<out.length;i++){
      if(out[i].el===el)return;
      if(out[i].el.contains(el))return;
    }
    var kept=[];
    for(var j=0;j<out.length;j++){if(!el.contains(out[j].el))kept.push(out[j]);}
    out=kept;
    out.push({el:el,strategy:strategy});
  }
  var cards=document.querySelectorAll(CARD);
  for(var c=0;c<cards.length;c++){
    if(isInsideDrawerOrNav(cards[c])||isResolvedHistory(cards[c]))continue;
    add(cards[c],"data-testid");
  }
  var dialogs=document.querySelectorAll(DIALOG);
  for(var d=0;d<dialogs.length;d++){
    var dlg=dialogs[d];
    if(isInsideDrawerOrNav(dlg)||isResolvedHistory(dlg))continue;
    if(!hasKind(dlg,"DENY")||!hasAllow(dlg))continue;
    var f=readFields(dlg);
    add(dlg,Object.keys(f).length>0?"modal_kv_dialog":"localized_label");
  }
  if(out.length>0)return out;
  var all=document.querySelectorAll("button,[role=button]");
  for(var b=0;b<all.length;b++){
    if(isInsideDrawerOrNav(all[b]))continue;
    var t=txtOf(all[b]);
    if(!t||t.length>48||!DENY_RE.test(t))continue;
    var p=all[b].parentElement;
    for(var up=0;up<6&&p;up++){
      if(!isInsideDrawerOrNav(p)&&!isResolvedHistory(p)&&hasAllow(p)&&/approval|allow|deny|permission|review/i.test(txtOf(p))){add(p,"localized_label");break;}
      p=p.parentElement;
    }
  }
  if(out.length>0)return out;
  var prim=document.querySelectorAll(PRIM);
  for(var x=0;x<prim.length;x++){
    var par=prim[x].parentElement;
    if(par&&!isInsideDrawerOrNav(par)&&!isResolvedHistory(par)&&hasKind(par,"DENY"))add(par,"react_pill_fallback");
  }
  return out;
}
var seen={};var _cards={};
function pendingSignalFromText(t){
  var s=(t||"").toLowerCase();
  if(/needs review|review needed|perlu ditinjau|tinjau/.test(s))return "needs_review";
  if(/waiting for approval/.test(s))return "waiting_for_approval";
  if(/needs approval|approval needed/.test(s))return "needs_approval";
  if(/passing review request|review request/.test(s))return "passing_review_request";
  return "";
}
function findBanner(){
  var surface=document.querySelector(BACKGROUND_SURFACE_SELECTOR);
  if(surface&&!isInsideDrawerOrNav(surface)){
    var sb=surface.querySelector('button,[role="button"]');
    if(sb&&isSafeOpener(sb))return "background_surface";
  }
  var els=document.querySelectorAll('button,[role="button"]');
  for(var j=0;j<els.length;j++){
    var el=els[j];
    if(!isSafeOpener(el))continue;
    if(el.getAttribute&&el.getAttribute("role")==="tab")continue;
    var bt=normText(txtOf(el)||el.getAttribute("aria-label")||"");
    if(!bt||bt.length>80)continue;
    if(NON_APPROVAL_TAB_RE.test(bt))continue;
    if(!REVIEW_CONTROL_RE.test(bt))continue;
    var ctx="";
    var p=el.parentElement;
    for(var up=0;up<3&&p;up++){if(!isInsideDrawerOrNav(p))ctx+=" "+txtOf(p);p=p.parentElement;}
    var sig=pendingSignalFromText(bt+" "+ctx);
    if(!sig)continue;
    if(/^\s*review\s*$/.test(bt)&&!/\b(needs review|needs approval|waiting for approval|passing review request|review request)\b/i.test(ctx))continue;
    return sig;
  }
  return "";
}
function scan(trigger,force){
  trigger=trigger||"fresh_mutation";
  var cands=candidates();
  var count=cands.length;
  var present={};
  for(var i=0;i<count;i++){
    var el=cands[i].el;
    var strategy=cands[i].strategy;
    var fields=readFields(el);
    var title=noContentText(el);
    var heading=el.querySelector("h1,h2,h3,h4,[role=heading]");
    if(heading){var ht=txtOf(heading);if(ht)title=ht.slice(0,120);}
    var bs=btnMap(el);
    var btns=bs.map(function(x){return x.k;});
    var labels=btnLabels(bs);
    var action=(fields["action"]||"").trim();
    var safeText=safeSummary(fields)||noContentText(el);
    var cat=catOf(action||safeText);
    var id=idFor(el,strategy,fields,cat,btns);
    present[id]=true;
    _cards[id]=el;
    if(seen[id]&&!force)continue;
    seen[id]=Date.now();
    if(window.MuseApprovalBridge){
      window.MuseApprovalBridge.postMessage(JSON.stringify({
        type:"card",id:id,strategy:strategy,fields:fields,title:title,
        summary:safeSummary(fields)||noContentText(el),
        buttons:btns,buttonLabels:labels,trigger:trigger,
        visibilityState:document.visibilityState,queuePosition:i+1,queueTotal:count,
        checkout:PAY_RE.test(safeText),del:DEL_RE.test(safeText)
      }));
    }
  }
  for(var id2 in seen){
    if(!present[id2]){
      delete seen[id2];delete _cards[id2];
      if(window.MuseApprovalBridge){window.MuseApprovalBridge.postMessage(JSON.stringify({type:"card_gone",id:id2}));}
    }
  }
  var bannerLabel=findBanner();
  if(bannerLabel&&window.MuseApprovalBridge){
    window.MuseApprovalBridge.postMessage(JSON.stringify({type:"banner",label:bannerLabel}));
  }
  if(window.MuseApprovalBridge){
    var visibleIds=[];
    for(var pid in present){visibleIds.push(pid);}
    var panelOpen=count>0||!!document.querySelector('[data-hatch-background-approval-surface="true"]');
    window.MuseApprovalBridge.postMessage(JSON.stringify({
      type:"snapshot",visibleIds:visibleIds,hasBanner:!!bannerLabel,panelOpen:panelOpen
    }));
  }
}
function replyExec(id,reqId,ok,reason){
  if(window.MuseApprovalBridge){
    try{window.MuseApprovalBridge.postMessage(JSON.stringify({type:"exec_result",reqId:reqId,id:id,ok:!!ok,reason:reason||""}));}catch(e){}
  }
}
function openAlwaysMenu(card,cb){
  var direct=null;
  var ms=btnMap(card);
  for(var i=0;i<ms.length;i++){if(ms[i].k==="ALWAYS_ALLOW"||ms[i].k==="ALWAYS_RECIPIENT"){direct=ms[i].el;break;}}
  if(direct){cb(direct);return;}
  var trigger=null;
  var ts=card.querySelectorAll('[aria-haspopup="menu"],button,[role=button]');
  for(var t=0;t<ts.length;t++){
    if(!isElClickable(ts[t]))continue;
    var tx=txtOf(ts[t])||ts[t].getAttribute("aria-label")||"";
    if(ts[t].getAttribute&&ts[t].getAttribute("aria-haspopup")==="menu"){trigger=ts[t];break;}
    if(/more allow options|more options|always/i.test(tx)){trigger=ts[t];break;}
  }
  if(!trigger){cb(null);return;}
  fireClick(trigger);
  var tries=0;
  var poll=function(){
    var ctrl=trigger.getAttribute?trigger.getAttribute("aria-controls"):null;
    var menu=ctrl?document.getElementById(ctrl):null;
    if(!menu){var menus=document.querySelectorAll('[role="menu"],[data-radix-menu-content]');menu=menus.length?menus[menus.length-1]:null;}
    if(menu){
      var items=menu.querySelectorAll('[role="menuitem"],[role="menuitemradio"],button,[role=button]');
      for(var i=0;i<items.length;i++){
        var it=items[i];var tx=txtOf(it)||(it.getAttribute&&it.getAttribute("aria-label"))||"";
        if(isElClickable(it)&&(ALWAYS_RE.test(tx)||ALLOW_ALWAYS_RE.test(tx))){cb(it);return;}
      }
    }
    tries++;
    if(tries<10){setTimeout(poll,100);}
    else{
      try{document.dispatchEvent(new KeyboardEvent("keydown",{key:"Escape",bubbles:true}));}catch(e){}
      cb(null);
    }
  };
  setTimeout(poll,50);
}
window.__mhExecuteApprovalAsync=function(id,btnKind,reqId){
  var c=_cards[id];
  if(!c||!c.isConnected){scan("manual_toggle");c=_cards[id];}
  if(!c){replyExec(id,reqId,false,"already_gone");return false;}
  var retried=false;
  var doClick=function(el){
    if(!el||!isElClickable(el)){replyExec(id,reqId,false,"button_not_clickable");return;}
    fireClick(el);
    var attempts=0;
    var verify=function(){
      attempts++;
      var stillCard=document.contains(c)&&c.isConnected;
      var stillVisible=stillCard&&isElClickable(c);
      var bs=stillCard?btnMap(c):[];
      var sameBtn=false;
      for(var i=0;i<bs.length;i++){if(bs[i].k===btnKind&&isElClickable(bs[i].el)){sameBtn=true;break;}}
      if(!stillCard||!stillVisible||bs.length===0||!sameBtn){replyExec(id,reqId,true,"clicked");return;}
      if(attempts<12){setTimeout(verify,100);return;}
      if(!retried){
        retried=true;
        if(btnKind!=="ALWAYS_ALLOW"&&btnKind!=="ALWAYS_RECIPIENT"){
          var alts=pickButtons(c,btnKind).filter(function(candidate){return candidate!==el&&document.contains(candidate)&&candidate.isConnected&&isElClickable(candidate);});
          if(alts.length){fireClick(alts[0]);attempts=0;setTimeout(verify,100);return;}
        }
      }
      replyExec(id,reqId,false,"click_no_effect");
    };
    setTimeout(verify,100);
  };
  if(btnKind==="ALWAYS_ALLOW"||btnKind==="ALWAYS_RECIPIENT"){
    openAlwaysMenu(c,function(item){
      if(!item){replyExec(id,reqId,false,"always_option_not_found");return;}
      doClick(item);
    });
    return true;
  }
  var pick=pickButton(c,btnKind);
  if(!pick){replyExec(id,reqId,false,"button_not_found");return false;}
  doClick(pick);
  return true;
};
window.__mhExecuteApproval=function(id,btnKind){
  var c=_cards[id];
  if(!c||!c.isConnected){scan("manual_toggle");c=_cards[id];}
  if(!c)return false;
  var pick=pickButton(c,btnKind);
  if(!pick)return false;
  return fireClick(pick);
};
window.__mhHeartbeat=function(){scan("heartbeat");};
window.__mhRescan=function(trigger){scan(trigger||"manual_toggle",true);};
window.__mhSetAutoApprove=function(enabled){_cards={};scan("manual_toggle",true);};
function isPendingSignal(sig){
  return sig==="background_surface"||sig==="needs_review"||sig==="needs_approval"||sig==="waiting_for_approval"||sig==="passing_review_request";
}
function findBackgroundSurfaceButton(sig){
  var surface=document.querySelector(BACKGROUND_SURFACE_SELECTOR);
  if(!surface||isInsideDrawerOrNav(surface))return null;
  var b=surface.querySelector('button,[role="button"]');
  return (b&&isSafeOpener(b))?b:null;
}
function findPendingBannerControl(sig){
  var bs=document.querySelectorAll('button,[role="button"]');
  for(var i=0;i<bs.length;i++){
    var el=bs[i];
    if(!isSafeOpener(el))continue;
    if(el.getAttribute&&el.getAttribute("role")==="tab")continue;
    var bt=normText(txtOf(el)||el.getAttribute("aria-label")||"");
    if(!bt||bt.length>80)continue;
    if(NON_APPROVAL_TAB_RE.test(bt))continue;
    if(!REVIEW_CONTROL_RE.test(bt))continue;
    var ctx="";
    var p=el.parentElement;
    for(var up=0;up<3&&p;up++){if(!isInsideDrawerOrNav(p))ctx+=" "+txtOf(p);p=p.parentElement;}
    var ctxSig=pendingSignalFromText(bt+" "+ctx);
    if(/^\s*review\s*$/.test(bt)&&!/\b(needs review|needs approval|waiting for approval|passing review request|review request)\b/i.test(ctx))continue;
    if(!ctxSig)continue;
    if(ctxSig===sig||(sig==="needs_approval"&&ctxSig==="waiting_for_approval")||(sig==="waiting_for_approval"&&ctxSig==="needs_approval"))return el;
  }
  return null;
}
function findApprovalsTab(){
  var tabs=document.querySelectorAll('button[aria-pressed]');
  for(var i=0;i<tabs.length;i++){
    var tab=tabs[i];
    if(!isSafeOpener(tab))continue;
    var aria=normText(tab.getAttribute("aria-label")||"");
    var txt=normText(txtOf(tab));
    var label=aria||txt;
    if(!label||aria.indexOf("history")>=0||txt.indexOf("history")>=0)continue;
    if(NON_APPROVAL_TAB_RE.test(label)||NON_APPROVAL_TAB_RE.test(txt))continue;
    if(!APPROVALS_TAB_RE.test(label))continue;
    if(tab.getAttribute("aria-pressed")==="true")continue;
    return tab;
  }
  return null;
}
function recordOpenerClick(el,matchedRule,signal,cooldownState){
  if(!window.MuseApprovalBridge)return;
  var tag=(el&&el.tagName)?el.tagName.toLowerCase():"none";
  var role=((el&&el.getAttribute&&el.getAttribute("role"))||"button").toLowerCase();
  window.MuseApprovalBridge.postMessage(JSON.stringify({
    type:"opener_click",controlTag:tag,role:role,matchedRule:matchedRule,
    pendingSignal:signal,insideDrawerOrNav:isInsideDrawerOrNav(el),cooldownState:cooldownState||"allowed"
  }));
}
window.__mhExpandBanner=function(sig){
  if(!isPendingSignal(sig))return false;
  var target=null;
  var rule="";
  var bg=findBackgroundSurfaceButton(sig);
  if(bg){target=bg;rule="background_surface_button";}
  if(!target){var b=findPendingBannerControl(sig);if(b){target=b;rule="pending_banner_control";}}
  if(!target){var tab=findApprovalsTab();if(tab){target=tab;rule="approvals_tab_pending_signal";}}
  if(!target){
    var av=document.querySelector('[data-hatch-avatar-interaction="true"]');
    if(av&&isSafeOpener(av)){target=av;rule="avatar_pending_signal";}
  }
  if(!target||isInsideDrawerOrNav(target))return false;
  fireClick(target);
  recordOpenerClick(target,rule,sig,"allowed");
  var delays=[150,400,900,1500];
  for(var d=0;d<delays.length;d++){setTimeout(function(){scan("review_expand");},delays[d]);}
  setTimeout(function(){
    if(!isPendingSignal(sig)||rule!=="avatar_pending_signal")return;
    var tab=findApprovalsTab();
    if(tab&&!isInsideDrawerOrNav(tab)){
      fireClick(tab);
      recordOpenerClick(tab,"approvals_tab_pending_signal",sig,"allowed");
      setTimeout(function(){scan("review_expand");},300);
    }
  },450);
  setTimeout(function(){
    if(!window.MuseApprovalBridge)return;
    var n=candidates().length;
    window.MuseApprovalBridge.postMessage(JSON.stringify({type:"opener_result",pendingSignal:sig,pendingCount:n}));
  },1800);
  return true;
};
var mc=new MessageChannel();
mc.port1.onmessage=function(){scan("fresh_mutation");};
var obs=new MutationObserver(function(){mc.port2.postMessage(0);});
try{obs.observe(document,{childList:true,subtree:true,attributes:true,attributeFilter:["disabled","aria-disabled","aria-hidden","inert","style","class","aria-expanded","aria-pressed"]});}catch(e){}
setInterval(function(){scan("heartbeat");},2000);
})();""".trimIndent()
    }
}
