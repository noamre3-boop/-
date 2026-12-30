/* Small helpers that every game needs again and again, so that the model does not write them each time. No looks, no levels, no game. */
window.K=(()=>{
const keys={},hit={},ptr={x:0,y:0,down:false,tap:false};let ac,mute=false,shakeT=0,shakeP=0,parts=[],texts=[],tweens=[],timers=[],seed=1;
const low=k=>k===' '?'space':k.toLowerCase(),code=e=>/^Key[A-Z]$/.test(e.code||'')?e.code[3].toLowerCase():low(e.key||'');
addEventListener('keydown',e=>{const k=code(e);if(!keys[k])hit[k]=true;keys[k]=true;if(/^(arrow|space)/.test(k)&&!/INPUT|TEXTAREA/.test((e.target||{}).tagName))e.preventDefault()});
addEventListener('keyup',e=>{keys[code(e)]=false});addEventListener('blur',()=>{for(const k in keys)keys[k]=false;ptr.down=false});
const audio=()=>{ac=ac||new(window.AudioContext||window.webkitAudioContext)();if(ac.state=='suspended')ac.resume();return ac};
const names={left:['arrowleft','a'],right:['arrowright','d'],up:['arrowup','w'],down:['arrowdown','s'],jump:['space','arrowup','w'],fire:['space','enter']};
const K={
 key:n=>(names[n]||[n]).some(k=>keys[k]),
 pressed:n=>(names[n]||[n]).some(k=>hit[k]),
 axis:()=>{let x=(K.key('right')?1:0)-(K.key('left')?1:0),y=(K.key('down')?1:0)-(K.key('up')?1:0);const l=Math.hypot(x,y)||1;return{x:x/l,y:y/l}},
 pointer:ptr,
 canvas(o={}){const c=o.el||document.createElement('canvas'),g=c.getContext('2d');if(!c.isConnected){document.body.style.margin=0;document.body.style.overflow='hidden';document.body.appendChild(c)}c.style.display='block';c.style.touchAction='none';const W=o.w,H=o.h;const fit=()=>{const r=Math.min(2,devicePixelRatio||1),w=innerWidth,h=innerHeight,s=W?Math.min(w/W,h/H):1;c.w=W||w;c.h=H||h;c.style.width=c.w*s+'px';c.style.height=c.h*s+'px';if(W)c.style.margin=(h-H*s)/2+'px auto 0';c.width=Math.round(c.w*s*r);c.height=Math.round(c.h*s*r);g.setTransform(s*r,0,0,s*r,0,0)};fit();addEventListener('resize',fit);
  const at=e=>{const b=c.getBoundingClientRect();ptr.x=(e.clientX-b.left)*c.w/b.width;ptr.y=(e.clientY-b.top)*c.h/b.height};c.addEventListener('pointerdown',e=>{at(e);ptr.down=ptr.tap=true});addEventListener('pointermove',at);addEventListener('pointerup',()=>ptr.down=false);return{c,g,get w(){return c.w},get h(){return c.h}}},
 loop(f){let last=0,on=true;const go=t=>{if(!on)return;requestAnimationFrame(go);const dt=Math.min(.05,(t-last)/1000||0);last=t;for(let i=timers.length;i--;){const q=timers[i];if((q.t-=dt)<=0){q.every?q.t+=q.every:timers.splice(i,1);q.f()}}for(let i=tweens.length;i--;){const q=tweens[i];q.p=Math.min(1,q.p+dt/q.d);const e=q.e(q.p);for(const k in q.to)q.o[k]=q.from[k]+(q.to[k]-q.from[k])*e;if(q.p>=1){tweens.splice(i,1);q.done&&q.done()}}shakeT=Math.max(0,shakeT-dt);f(dt,t/1000);for(const k in hit)delete hit[k];ptr.tap=false};requestAnimationFrame(go);return()=>on=false},
 rand:(a=1,b)=>b===undefined?Math.random()*a:a+Math.random()*(b-a),
 int:(a,b)=>Math.floor(a+Math.random()*(b-a+1)),
 pick:l=>l[Math.floor(Math.random()*l.length)],
 shuffle:l=>{for(let i=l.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[l[i],l[j]]=[l[j],l[i]]}return l},
 seed(n){if(n!==undefined)seed=n>>>0||1;seed=(seed*1664525+1013904223)>>>0;return seed/4294967296},
 clamp:(v,a,b)=>Math.max(a,Math.min(b,v)),
 lerp:(a,b,t)=>a+(b-a)*t,
 dist:(a,b)=>Math.hypot(a.x-b.x,a.y-b.y),
 angle:(a,b)=>Math.atan2(b.y-a.y,b.x-a.x),
 hitBox:(a,b)=>a.x<b.x+b.w&&a.x+a.w>b.x&&a.y<b.y+b.h&&a.y+a.h>b.y,
 hitCircle:(a,b)=>Math.hypot(a.x-b.x,a.y-b.y)<a.r+b.r,
 hitMix:(c,b)=>Math.hypot(c.x-K.clamp(c.x,b.x,b.x+b.w),c.y-K.clamp(c.y,b.y,b.y+b.h))<c.r,
 move(o,dt,solids=[]){o.vx=o.vx||0;o.vy=o.vy||0;o.ground=false;o.x+=o.vx*dt;for(const s of solids)if(K.hitBox(o,s)){o.x=o.vx>0?s.x-o.w:s.x+s.w;o.vx=0}o.y+=o.vy*dt;for(const s of solids)if(K.hitBox(o,s)){if(o.vy>0){o.y=s.y-o.h;o.ground=true}else o.y=s.y+s.h;o.vy=0}return o},
 walk(yaw,speed=5,a=K.axis()){const s=Math.sin(yaw),c=Math.cos(yaw);return{x:(-a.y*s-a.x*c)*speed,z:(-a.y*c+a.x*s)*speed}},
 look:yaw=>({x:Math.sin(yaw),z:Math.cos(yaw)}),
 shot(from,to,who,r=.5,h=2){const x=to.x-from.x,z=to.z-from.z,l=x*x+z*z||1,q=K.clamp(((who.x-from.x)*x+(who.z-from.z)*z)/l,0,1),y=from.y+(to.y-from.y)*q;return Math.hypot(from.x+x*q-who.x,from.z+z*q-who.z)<r&&y>who.y-.1&&y<who.y+h},
 burst(x,y,o={}){for(let i=0;i<(o.n||14)&&parts.length<900;i++){const a=o.angle===undefined?Math.random()*6.283:o.angle+(Math.random()-.5)*(o.spread||1),v=(o.speed||160)*(.3+Math.random()*.7);parts.push({x,y,vx:Math.cos(a)*v,vy:Math.sin(a)*v,g:o.gravity||0,r:(o.size||4)*(.5+Math.random()*.7),c:Array.isArray(o.color)?K.pick(o.color):o.color||'#fff',t:0,l:(o.life||.6)*(.6+Math.random()*.6)})}},
 float(t,x,y,c='#fff',s=20){texts.push({t,x,y,c,s,a:0})},
 effects(g,dt){for(let i=parts.length;i--;){const p=parts[i];p.t+=dt;if(p.t>=p.l){parts.splice(i,1);continue}p.vy+=p.g*dt;p.x+=p.vx*dt;p.y+=p.vy*dt;g.globalAlpha=1-p.t/p.l;g.fillStyle=p.c;g.beginPath();g.arc(p.x,p.y,p.r,0,7);g.fill()}for(let i=texts.length;i--;){const p=texts[i];p.a+=dt;if(p.a>=1){texts.splice(i,1);continue}g.globalAlpha=1-p.a;K.text(g,p.t,p.x,p.y-p.a*46,{size:p.s,color:p.c})}g.globalAlpha=1},
 shake(p=8,t=.3){shakeP=p;shakeT=t},
 camera(g,x=0,y=0,z=1,draw){g.save();const s=shakeT>0?shakeP*shakeT*3:0;g.scale(z,z);g.translate(-x+(Math.random()-.5)*s,-y+(Math.random()-.5)*s);try{draw()}finally{g.restore()}},
 tween(o,to,d=.3,done,e=p=>1-(1-p)**3){const from={};for(const k in to)from[k]=o[k];tweens.push({o,to,from,d,done,e,p:0})},
 after(t,f){timers.push({t,f})},
 every(t,f){timers.push({t,f,every:t})},
 sound(f=440,d=.12,type='square',to=f,v=.12){if(mute)return;try{const a=audio(),o=a.createOscillator(),g=a.createGain(),n=a.currentTime;o.type=type;o.frequency.setValueAtTime(Math.max(1,f),n);o.frequency.exponentialRampToValueAtTime(Math.max(1,to),n+d);g.gain.setValueAtTime(v,n);g.gain.exponentialRampToValueAtTime(.0001,n+d);o.connect(g).connect(a.destination);o.start();o.stop(n+d)}catch(e){}},
 noise(d=.25,v=.2,cut=1200){if(mute)return;try{const a=audio(),b=a.createBuffer(1,Math.max(1,a.sampleRate*d),a.sampleRate),x=b.getChannelData(0);for(let i=0;i<x.length;i++)x[i]=(Math.random()*2-1)*(1-i/x.length);const s=a.createBufferSource(),f=a.createBiquadFilter(),g=a.createGain();s.buffer=b;f.frequency.value=cut;g.gain.value=v;s.connect(f).connect(g).connect(a.destination);s.start()}catch(e){}},
 save(k,v){try{localStorage.setItem('k_'+location.pathname+k,JSON.stringify(v))}catch(e){}},
 load(k,d){try{const v=localStorage.getItem('k_'+location.pathname+k);return v===null?d:JSON.parse(v)}catch(e){return d}},
 text(g,t,x,y,o={}){g.font=(o.weight||'bold')+' '+(o.size||20)+'px '+(o.font||'system-ui,sans-serif');g.textAlign=o.align||'center';g.textBaseline=o.base||'middle';g.direction=/[\u05d0-\u05ea]/.test(t)?'rtl':'ltr';if(o.outline){g.lineWidth=o.width||4;g.strokeStyle=o.outline;g.lineJoin='round';g.strokeText(t,x,y)}g.fillStyle=o.color||'#fff';g.fillText(t,x,y)},
 round(g,x,y,w,h,r=8,c){g.beginPath();g.roundRect(x,y,w,h,r);if(c){g.fillStyle=c;g.fill()}},
};return K})();
