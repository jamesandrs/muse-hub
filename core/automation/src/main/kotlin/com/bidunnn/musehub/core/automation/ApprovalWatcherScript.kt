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
var BANNER_RE=/\b(Review|Needs review|Approvals|perlu ditinjau)\b/i;
var LABELS=["action","account","branch or ref","repository owner","repository","file path","commit","perpage"];
var ACCOUNT_SALT="$accountSalt";
var _origVis=null,_origHidden=null;
try{_origVis=Object.getOwnPropertyDescriptor(Document.prototype,"visibilityState")||Object.getOwnPropertyDescriptor(document,"visibilityState");}catch(e){}
try{_origHidden=Object.getOwnPropertyDescriptor(Document.prototype,"hidden")||Object.getOwnPropertyDescriptor(document,"hidden");}catch(e){}
function realVisibility(){try{if(_origVis&&_origVis.get){return _origVis.get.call(document);}}catch(e){}return document.visibilityState;}
window.__mhSetWatched=function(enabled){
  try{
    if(enabled){
      Object.defineProperty(document,"visibilityState",{get:function(){return "visible";},configurable:true});
      Object.defineProperty(document,"hidden",{get:function(){return false;},configurable:true});
    }else{
      if(_origVis){Object.defineProperty(document,"visibilityState",_origVis);}else{try{delete document.visibilityState;}catch(e){}}
      if(_origHidden){Object.defineProperty(document,"hidden",_origHidden);}else{try{delete document.hidden;}catch(e){}}
    }
  }catch(e){}
};
$watchedStartup
function containsWord(lower,needle){var from=0;while(true){var pos=lower.indexOf(needle,from);if(pos<0)return false;var end=pos+needle.length;var beforeOk=pos===0||!/[a-z0-9]/.test(lower.charAt(pos-1));var afterOk=end>=lower.length||!/[a-z0-9]/.test(lower.charAt(end));if(beforeOk&&afterOk)return true;from=pos+1;}}
function isConnectorRead(t){var lower=(t||"").toLowerCase();var r=false;for(var i=0;i<READ_VERBS.length;i++){if(containsWord(lower,READ_VERBS[i])){r=true;break;}}if(!r)return false;var s=false;for(var j=0;j<SERVICE_NOUNS.length;j++){if(containsWord(lower,SERVICE_NOUNS[j])){s=true;break;}}if(!s)return false;for(var k=0;k<WRITE_VERBS.length;k++){if(containsWord(lower,WRITE_VERBS[k]))return false;}return true;}
function allowRank(t){if(!t||t.length>40)return -1;if(ALLOW_ONCE_RE.test(t))return 0;if(ALLOW_ALWAYS_RE.test(t))return 3;if(ALLOW_RE.test(t))return 1;if(/^(details?|more|learn more|detail|selengkapnya)\b/.test(t))return -1;if(/^(view|see|show|open|read|check|lihat|buka|baca|cek|periksa|tampilkan)\s+(details?|more|detail|selengkapnya|all|semua)\b/.test(t))return -1;if(NAV_ACTION.test(t))return 4;if(ACTION_ALLOW.test(t))return 2;return -1;}
function catOf(t){if(PAY_RE.test(t))return "CHECKOUT";if(DEL_RE.test(t))return "PERMANENT_DELETE";if(isConnectorRead(t))return "CONNECTOR_READ";if(/upload|unggah/i.test(t))return "UPLOAD";if(/browse|visit|open/i.test(t))return "BROWSE";return "ACTION";}
function fireClick(el){try{el.scrollIntoView({block:"nearest"});}catch(e){}var ev=["pointerdown","mousedown","pointerup","mouseup"];for(var i=0;i<ev.length;i++){try{el.dispatchEvent(new MouseEvent(ev[i],{bubbles:true,cancelable:true,view:window}));}catch(e){}}try{el.click();}catch(e){}}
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
function btnMap(card){
  var out=[];
  var els=card.querySelectorAll("button,[role=button],div[tabindex],span[tabindex],div,span");
  var p=card.querySelector(PRIM);
  if(p)out.push({k:"ALLOW_ONCE",el:p});
  for(var i=0;i<els.length;i++){
    var el=els[i];
    var tag=el.tagName;
    if((tag==="DIV"||tag==="SPAN")&&el.children.length>2)continue;
    if(tag==="DIV"||tag==="SPAN"){var cs=null;try{cs=window.getComputedStyle(el);}catch(e){}if(!el.hasAttribute("tabindex")&&el.getAttribute("role")!=="button"&&(!cs||cs.cursor!=="pointer"))continue;}
    var tx=txtOf(el)||((el.getAttribute&&el.getAttribute("aria-label"))||"");
    if(!tx||tx.length>48)continue;
    if(DENY_RE.test(tx))out.push({k:"DENY",el:el});
    else if(ALWAYS_RECIP_RE.test(tx))out.push({k:"ALWAYS_RECIPIENT",el:el});
    else if(ALLOW_ALWAYS_RE.test(tx))out.push({k:"ALWAYS_ALLOW",el:el});
    else if(ALLOW_ONCE_RE.test(tx))out.push({k:"ALLOW_ONCE",el:el});
    else if(allowRank(tx)>=0)out.push({k:"ALLOW_ONCE",el:el});
  }
  return out;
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
var _nodeState=new WeakMap();var _nonceSeq=0;
function isStableId(id){return !!id&&!/^(radix|headlessui|:r|rc_|react-aria)/.test(id);}
function idFor(el,strategy,fields,cat,btns){
  var explicit=el.getAttribute("data-approval-id")||el.getAttribute("data-maa-approval-id")||el.getAttribute("data-hatch-approval-id")||(isStableId(el.id)?el.id:"");
  if(explicit)return explicit;
  var base=[ACCOUNT_SALT,strategy,(fields["action"]||"").trim(),repoOf(fields),(fields["branch or ref"]||"").trim(),(fields["file path"]||"").trim(),cat,btns.slice().sort().join(",")].join("|");
  var fp=fnv1a(base);
  var st=_nodeState.get(el);
  if(!st||st.fp!==fp){st={fp:fp,nonce:++_nonceSeq};_nodeState.set(el,st);}
  return "fp_"+fp+"_"+st.nonce;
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
  for(var c=0;c<cards.length;c++)add(cards[c],"data-testid");
  var dialogs=document.querySelectorAll(DIALOG);
  for(var d=0;d<dialogs.length;d++){
    var dlg=dialogs[d];
    if(!hasKind(dlg,"DENY")||!hasAllow(dlg))continue;
    var f=readFields(dlg);
    add(dlg,Object.keys(f).length>0?"modal_kv_dialog":"localized_label");
  }
  if(out.length>0)return out;
  var all=document.querySelectorAll("button,[role=button]");
  for(var b=0;b<all.length;b++){
    var t=txtOf(all[b]);
    if(!t||t.length>48||!DENY_RE.test(t))continue;
    var p=all[b].parentElement;
    for(var up=0;up<6&&p;up++){
      if(hasAllow(p)&&/approval|allow|deny|permission|review/i.test(txtOf(p))){add(p,"localized_label");break;}
      p=p.parentElement;
    }
  }
  if(out.length>0)return out;
  var prim=document.querySelectorAll(PRIM);
  for(var x=0;x<prim.length;x++){
    var par=prim[x].parentElement;
    if(par&&hasKind(par,"DENY"))add(par,"react_pill_fallback");
  }
  return out;
}
var seen={};var _cards={};
function scan(trigger){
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
    if(seen[id])continue;
    seen[id]=Date.now();
    if(window.MuseApprovalBridge){
      window.MuseApprovalBridge.postMessage(JSON.stringify({
        type:"card",id:id,strategy:strategy,fields:fields,title:title,
        summary:safeSummary(fields)||noContentText(el),
        buttons:btns,buttonLabels:labels,trigger:trigger,
        visibilityState:realVisibility(),queuePosition:i+1,queueTotal:count,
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
  var bannerEls=document.querySelectorAll("button,[role=button]");
  for(var j=0;j<bannerEls.length;j++){
    var bt=txtOf(bannerEls[j]);
    if(bt&&bt.length<=36&&BANNER_RE.test(bt)&&window.MuseApprovalBridge){
      window.MuseApprovalBridge.postMessage(JSON.stringify({type:"banner",label:bt}));
      break;
    }
  }
}
window.__mhExecuteApproval=function(id,btnKind){
  var c=_cards[id];
  if(!c||!c.isConnected){scan("manual_toggle");c=_cards[id];}
  if(!c)return false;
  var ms=btnMap(c);
  var pick=null;
  for(var i=0;i<ms.length;i++){if(ms[i].k===btnKind){pick=ms[i].el;break;}}
  if(!pick&&btnKind!=="DENY"){for(var j=0;j<ms.length;j++){if(ms[j].k==="ALLOW_ONCE"||ms[j].k==="ALWAYS_ALLOW"||ms[j].k==="ALWAYS_RECIPIENT"){pick=ms[j].el;break;}}}
  if(!pick)return false;
  fireClick(pick);
  return true;
};
window.__mhHeartbeat=function(){scan("heartbeat");};
window.__mhRescan=function(trigger){seen={};scan(trigger||"manual_toggle");};
window.__mhSetAutoApprove=function(enabled){seen={};_cards={};scan("manual_toggle");};
window.__mhExpandBanner=function(label){var bs=document.querySelectorAll("button,[role=button]");for(var i=0;i<bs.length;i++){var t=txtOf(bs[i]);if(t&&t.length<=36&&(t===label||BANNER_RE.test(t))){fireClick(bs[i]);seen={};scan("review_expand");return true;}}return false;};
var mc=new MessageChannel();
mc.port1.onmessage=function(){scan("fresh_mutation");};
var obs=new MutationObserver(function(){mc.port2.postMessage(0);});
try{obs.observe(document,{childList:true,subtree:true});}catch(e){}
setInterval(function(){scan("heartbeat");},2000);
})();""".trimIndent()
    }
}
