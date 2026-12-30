package com.bidunnn.musehub.core.webviewengine

object AvatarProbeScript {
    fun build(): String = """(function(){
var el=document.querySelector('[data-hatch-avatar-slot="current"]');
var data='';
try{
if(location.origin==='https://muse.ai'&&(el&&(el.naturalWidth||el.videoWidth))){
var canvas=Object.assign(document.createElement('canvas'),{width:96,height:96});
canvas.getContext('2d').drawImage(el,0,0,96,96);
data=canvas.toDataURL('image/webp',0.8);
}
}catch(e){}
return JSON.stringify({avatar:data});
})()"""
}
