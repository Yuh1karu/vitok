/* yuneko: офлайн-режим. Уроки и тренажёр живут в index.html, Python и шрифты берутся из сети один раз и сохраняются. */
var APP='yuneko-app-5.15',RT='yuneko-rt';
var SHELL=['./','index.html','manifest.webmanifest','icon-192.png'];
var CDN=['cdn.jsdelivr.net','fonts.googleapis.com','fonts.gstatic.com'];
self.addEventListener('install',function(e){
  self.skipWaiting();
  e.waitUntil(caches.open(APP).then(function(c){return Promise.all(SHELL.map(function(u){return c.add(u).catch(function(){})}))}));
});
self.addEventListener('activate',function(e){
  e.waitUntil(caches.keys().then(function(ks){return Promise.all(ks.filter(function(k){return k.indexOf('yuneko-app-')==0&&k!=APP}).map(function(k){return caches.delete(k)}))}).then(function(){return self.clients.claim()}));
});
function fromCache(req,name){return caches.open(name).then(function(c){return c.match(req,{ignoreSearch:name==APP})})}
function put(name,req,res){return caches.open(name).then(function(c){return c.put(req,res)}).catch(function(){})}
function cdnFirst(req){
  return fromCache(req,RT).then(function(hit){
    if(hit)return hit;
    return fetch(req).then(function(res){if(res&&(res.ok||res.type=='opaque'))put(RT,req,res.clone());return res});
  });
}
function appFirstNet(req){
  var net=fetch(req).then(function(res){if(res&&res.ok)put(APP,req,res.clone());return res});
  var slow=new Promise(function(_,no){setTimeout(no,4000)});
  return Promise.race([net,slow]).catch(function(){
    return fromCache(req,APP).then(function(hit){
      if(hit)return hit;
      if(req.mode=='navigate')return fromCache('index.html',APP).then(function(h){return h||net});
      return net;
    });
  });
}
self.addEventListener('fetch',function(e){
  var req=e.request;if(req.method!='GET')return;
  var u=new URL(req.url);
  if(u.origin==self.location.origin){e.respondWith(appFirstNet(req));return}
  if(CDN.indexOf(u.hostname)>=0)e.respondWith(cdnFirst(req));
});
