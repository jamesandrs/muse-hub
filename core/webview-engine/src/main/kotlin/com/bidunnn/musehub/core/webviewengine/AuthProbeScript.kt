package com.bidunnn.musehub.core.webviewengine

object AuthProbeScript {
    fun build(): String = """(function(){
var login=document.querySelector('[data-testid="native-auth-access-pane"], input[type="password"]')!=null;
function visible(e){try{if(typeof e.checkVisibility==='function'&&!e.checkVisibility())return false;var cs=window.getComputedStyle(e);if(cs.display==='none'||cs.visibility==='hidden'||parseFloat(cs.opacity)===0)return false;var r=e.getBoundingClientRect();return r.width>0&&r.height>0;}catch(e){return false;}}
var editors=document.querySelectorAll('textarea, [contenteditable="true"]');
var chat=false;
for(var i=0;i<editors.length;i++){var e=editors[i];if(!visible(e))continue;if(e.disabled||e.readOnly)continue;if(e.closest&&e.closest('[data-testid="hatch-side-chats-panel-content"]'))continue;chat=true;break;}
return JSON.stringify({login:login,chat:chat});
})()"""
}
