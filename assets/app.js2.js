var $=function(i){return document.getElementById(i)};
function g(k,d){return localStorage.getItem(k)||d}
function L(){return g('lang','hi-IN')}
var SPR=new Image();SPR.src='mahi_sprite.jpg';
var FW=390,FH=439,cx=$('cv').getContext('2d');
var SEQ={greet:[2,1,2,1,0],explain:[3,0,3,0],care:[4,0,4,0],shy:[5,0,5,0],tease:[6,0,6,0],cheer:[7,0,7,0],calm:[0,0,3,0,0,4]};
var STEP={greet:500,explain:800,care:900,shy:800,tease:700,cheer:450,calm:1000};
var mode='idle',emo='calm',pend='calm',t0=0,shown=0,to=0,ts0=0,nextBlip=0,blipEnd=0;
function drawFrame(i,a){
 cx.globalAlpha=a;
 cx.drawImage(SPR,(i%3)*FW,Math.floor(i/3)*FH,FW,FH,0,0,FW,FH);
}
function loop(ts){
 var i=0;
 if(mode=='talk'){var s=SEQ[emo];i=s[Math.floor((ts-t0)/STEP[emo])%s.length]}
 else if(mode=='wait'){i=4}
 else{
  if(!nextBlip)nextBlip=ts+9000;
  if(ts>nextBlip){blipEnd=ts+900;nextBlip=ts+9000+Math.random()*7000}
  if(ts<blipEnd)i=6;
 }
 if(i!==to){shown=to;to=i;ts0=ts}
 var a=Math.min(1,(ts-ts0)/280);a=a*a*(3-2*a);
 if(a>=1)shown=to;
 if(SPR.complete&&SPR.naturalWidth>0){
  drawFrame(shown,1);
  if(shown!==to)drawFrame(to,a);
 }
 requestAnimationFrame(loop);
}
requestAnimationFrame(loop);
function syncNative(){
 try{Android.saveSettings(g('key',''),g('model',''),L(),g('stt','g'))}catch(e){}
}
function tg(){
 var s=$('set');
 s.style.display=s.style.display=='flex'?'none':'flex';
 $('key').value=g('key','');
 $('model').value=g('model','');
 $('voice').value=g('voice','Leda');
 $('lang').value=L();
 $('stt').value=g('stt','g');
}
function sv(){
 localStorage.setItem('key',$('key').value.trim());
 localStorage.setItem('model',$('model').value.trim());
 localStorage.setItem('voice',$('voice').value);
 localStorage.setItem('lang',$('lang').value);
 localStorage.setItem('stt',$('stt').value);
 syncNative();
 tg();add('माही','सेव हो गया!');
}
function heyUI(){
 var on=false;
 try{on=Android.heyState()=='on'}catch(e){}
 $('hey').textContent=on?'👂 Hey Mahi: चालू (ऐप से बाहर जाओ और "हे माही" बोलो)':'👂 Hey Mahi: बंद (चालू करने के लिए दबाओ)';
 $('hey').classList.toggle('on',on);
}
function toggleHey(){
 var on=false;
 try{on=Android.heyState()=='on'}catch(e){}
 if(!on&&!g('key','')){add('माही','पहले ⚙ में API चाबी डालकर Save करो।');return}
 syncNative();
 var r=Android.heySet(on?'off':'on');
 if(r=='perm'){add('माही','माइक की अनुमति दे दो, फिर दोबारा दबाओ।');return}
 heyUI();
 if(r=='on')add('माही','Hey Mahi चालू हो गया। अब ऐप से बाहर जाओ, ऊपर "Mahi is listening" की नोटिफ़िकेशन दिखेगी। फिर बोलो: हे माही, कैसे हो।');
 else add('माही','Hey Mahi बंद कर दिया।');
}
syncNative();heyUI();
var h=new Date().getHours();
$('gr').textContent=(h<12?'Good morning':h<17?'Good afternoon':'Good evening')+', Ashu 😍';
function add(w,t){var c=$('ch');c.innerHTML+='<div><b>'+w+':</b> '+t+'</div>';c.scrollTop=c.scrollHeight}
function st(t){$('sub').textContent=t}
var live=false,empty=0,lastErr='',speaking=false,lt=0,skipUntil=0;
function listenNow(){
 if(!live||speaking)return;
 if(Date.now()-lt<1000)return;
 lt=Date.now();st('सुन रही हूँ...');Android.listen(L());
}
function stopSpeak(){
 Android.stopAudio();speaking=false;mode='idle';
}
function toggleLive(){
 if(speaking){
  stopSpeak();live=true;empty=0;
  $('mic').style.boxShadow='0 0 22px #ff4d6d';
  setTimeout(listenNow,300);return;
 }
 live=!live;empty=0;
 $('mic').style.boxShadow=live?'0 0 22px #ff4d6d':'none';
 if(live)listenNow();else{st('मुझसे कुछ भी पूछो');Android.stopAudio()}
}
function mouth(on){
 speaking=on;
 if(on){mode='talk';emo=pend;t0=performance.now();st('बोल रही हूँ... (टैप करके टोक सकते हो)')}
 else{
  mode='idle';
  st(live?'सुन रही हूँ...':'मुझसे कुछ भी पूछो');
  if(live)setTimeout(listenNow,700);
 }
}
function onLevel(i){
 if(i)add('माइक',i);
}
function onSttErr(m){
 add('सिस्टम','Gemini से सुनने में दिक्कत: '+String(m).slice(0,120));
 if(live)toggleLive();
}
function onHeard(t){
 if(t){empty=0;ask(t)}
 else if(live){
  empty++;
  if(empty>=4){toggleLive();add('माही','कोई आवाज़ नहीं आई, माइक बंद कर दिया। फिर से दबाओ।')}
  else setTimeout(listenNow,600);
 }
}
function clean(t){return t.replace(/\[[a-zA-Z]+\]/g,'').replace(/[*_#`]/g,'').replace(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}]/gu,'')}
async function getAudio(tx){
 var key=g('key','');
 try{
  var r=await fetch('https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash-lite-tts:generateContent?key='+key,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({contents:[{role:'user',parts:[{text:tx}]}],generationConfig:{responseModalities:['AUDIO'],speechConfig:{voiceConfig:{prebuiltVoiceConfig:{voiceName:g('voice','Leda')}}}}})});
  var j=await r.json();
  if(j.error)throw new Error(j.error.message);
  var p=j.candidates[0].content.parts[0];
  return p.inlineData||p.inline_data;
 }catch(e){
  lastErr=String(e.message||e);
  if(/quota|exceed|429|limit/i.test(lastErr)){
   skipUntil=Date.now()+900000;
   add('सिस्टम','Leda की फ्री लिमिट खत्म हो गई। 15 मिनट तक फ़ोन की आवाज़ चलेगी।');
  }else{
   add('सिस्टम','Leda की आवाज़ नहीं बनी: '+lastErr.slice(0,120));
  }
  return null;
 }
}
async function say(t,e,loc){
 pend=SEQ[e]?e:'calm';
 var tx=clean(t).slice(0,300),d=null;
 st('आवाज़ बना रही हूँ...');
 if(!loc&&Date.now()>skipUntil)d=await getAudio(tx);
 add('माही',clean(t));
 if(d){Android.playAudio(d.data,d.mimeType||d.mime_type||'')}
 else{Android.speak(tx,L())}
 setTimeout(function(){if(mode=='wait')mode='idle'},4000);
}
var STOP=['माही','please','प्लीज','प्लीज़','ज़रा','जरा','मेरे','लिए','मेरा','मेरी','मुझे','को','का','की','के','में','पर','से','एक','यार','अभी','जल्दी','करो','कर','करा','करें','दो','दे','दीजिए','दीजिये','करना','लगाओ','लगा','खोलो','खोल','खोलिए','खोलिये','चलाओ','चला','चालू','शुरू','open','start','play','सर्च','search','खोजो','ढूंढो','ढूँढो','सुनाओ','दिखाओ','लगाइए','और','तो','है','हो','हूँ','ना','न','the','a','on','in','for','to','call','कॉल','फोन','फ़ोन','dial','डायल','मिलाओ','अलार्म','alarm','टाइमर','timer','जलाओ','बंद','बुझाओ','हां','हाँ','सब','बढ़िया','ठीक','karo','kar','kholo','khol','do','de','mujhe','mera','meri','ko','ka','ki','ke','me','se','aur','yaar','jaldi','abhi','kardo','karna','lagao','laga'];
var APPS={'यूट्यूब':'youtube','व्हाट्सएप':'whatsapp','कैमरा':'camera','क्रोम':'chrome','गूगल':'google','गैलरी':'gallery|album|photos','एल्बम':'album|gallery','फोटो':'photos|gallery|album','फोटोज':'photos|gallery|album','इंस्टाग्राम':'instagram','इंस्टा':'instagram','फेसबुक':'facebook','टेलीग्राम':'telegram','स्नैपचैट':'snapchat','सेटिंग':'settings','सेटिंग्स':'settings','कैलकुलेटर':'calculator','घड़ी':'clock','क्लॉक':'clock','मैप्स':'maps','मैप':'maps','जीमेल':'gmail','प्लेस्टोर':'play store','फोन':'phone|dialer','मैसेज':'messages|message|sms','संदेश':'messages|message|sms','कैलेंडर':'calendar','म्यूजिक':'music','स्पॉटिफाई':'spotify','पेटीएम':'paytm','फोनपे':'phonepe','टर्मक्स':'termux','चैटजीपीटी':'chatgpt','क्लाउड':'claude','फाइल्स':'files','फ़ाइल्स':'files'};
var OPENV=/(खोल|\bopen\b|चला|चालू|शुरू|\bstart\b|\bplay\b|सुना|लगा|देख|दिखा|सर्च|\bsearch\b|खोज|ढूं|ढूँ)/;
var CM={'क':'k','ख':'k','ग':'g','घ':'g','च':'c','छ':'c','ज':'j','झ':'j','ट':'t','ठ':'t','ड':'d','ढ':'d','त':'t','थ':'t','द':'d','ध':'d','न':'n','ण':'n','प':'p','फ':'p','ब':'b','भ':'b','म':'m','य':'y','र':'r','ल':'l','व':'v','श':'s','ष':'s','स':'s','ह':'h','\u0958':'k','\u0959':'k','\u095a':'g','\u095b':'j','\u095c':'d','\u095d':'d','\u095e':'p','\u095f':'y'};
function skel(s){
 var o='';
 for(var i=0;i<s.length;i++){if(CM[s[i]])o+=CM[s[i]]}
 return o.replace(/(.)\1+/g,'$1');
}
function lev(a,b){
 var m=a.length,n=b.length,d=[],i,j;
 for(i=0;i<=m;i++){d[i]=[i]}
 for(j=0;j<=n;j++){d[0][j]=j}
 for(i=1;i<=m;i++){for(j=1;j<=n;j++){
  d[i][j]=Math.min(d[i-1][j]+1,d[i][j-1]+1,d[i-1][j-1]+(a[i-1]==b[j-1]?0:1));
 }}
 return d[m][n];
}
function appKey(name){
 var sk=skel(name);
 if(!sk)return null;
 var best=null,bd=99,k,d;
 for(k in APPS){d=lev(sk,skel(k));if(d<bd){bd=d;best=k}}
 var lim=sk.length<=3?0:(sk.length<=5?1:2);
 return bd<=lim?APPS[best]:null;
}
function norm(q){
 return q.toLowerCase()
  .replace(/[।?!,]/g,' ')
  .replace(/य[ुू]\s*-?\s*ट[ुू]?्?\s*(?:य[ुू])?\s*ब/g,'यूट्यूब')
  .replace(/you\s*tube/g,'youtube')
  .replace(/ओपे?न/g,'खोल')
  .replace(/व्?हा?ट्?स\s*[एऐ]प/g,'व्हाट्सएप')
  .replace(/आलार्म/g,'अलार्म')
  .replace(/टा[इय]मर/g,'टाइमर')
  .replace(/टो?र्च|टार्च|टोरच/g,'टॉर्च')
  .replace(/काल\s*(करो|कर|लगा|मिला)/g,'कॉल $1')
  .replace(/\s+/g,' ').trim();
}
function toks(q,extra){
 return q.split(' ').filter(function(w){return w&&STOP.indexOf(w)<0&&(!extra||extra.indexOf(w)<0)}).join(' ');
}
function parseDur(q){
 var s=0,f=false,m;
 if(m=q.match(/(\d+)\s*(?:घंटे|घंटा|\bhours?\b)/)){s+=parseInt(m[1],10)*3600;f=true}
 if(m=q.match(/(\d+)\s*(?:मिनट|\bminutes?\b|\bmin\b)/)){s+=parseInt(m[1],10)*60;f=true}
 if(m=q.match(/(\d+)\s*(?:सेकंड|सेकेंड|\bseconds?\b|\bsec\b)/)){s+=parseInt(m[1],10);f=true}
 return f?s:0;
}
function parseTime(q){
 var m=q.match(/(\d{1,2})(?:\s*[:.]\s*(\d{2}))?/);
 if(!m)return null;
 var h=parseInt(m[1],10),mi=m[2]?parseInt(m[2],10):0;
 var mm=q.match(/(\d{1,2})\s*बजकर\s*(\d{1,2})/);
 if(mm){h=parseInt(mm[1],10);mi=parseInt(mm[2],10)}
 else if(/साढ़े|साढे/.test(q))mi=30;
 else if(/सवा/.test(q))mi=15;
 else if(/पौने/.test(q)){h=h-1;mi=45}
 var pm=/शाम|रात|दोपहर|\bpm\b/.test(q),am=/सुबह|भोर|\bam\b/.test(q);
 if(pm&&h<12)h+=12;
 if(am&&h==12)h=0;
 if(/रात/.test(q)&&h==12)h=0;
 if(h<0||h>23||mi>59)return null;
 return [h,mi];
}
var YQSTOP=['माही','मेरे','मेरा','मेरी','मुझे','प्लीज','प्लीज़','please','ज़रा','जरा','यार','अभी','जल्दी','करो','कर','करा','दो','दे','दीजिए','दीजिये','करना','लगाओ','लगा','खोलो','खोल','खोलिए','खोलिये','चलाओ','चला','चालू','शुरू','open','start','play','प्ले','सुनाओ','सुना','बजाओ','बजा','दिखाओ','यूट्यूब','youtube','गाना','गाने','गीत','सॉन्ग','song','songs','वीडियो','video','videos','म्यूजिक','music','पर','वाला','वाली','कोई','एक','karo','kar','do','de','kholo','khol'];
function ytQuery(q){
 var w=q.split(' ').filter(function(x){return x&&YQSTOP.indexOf(x)<0});
 var tail=['का','की','के','को','में','से'];
 while(w.length&&tail.indexOf(w[w.length-1])>=0)w.pop();
 return w.join(' ');
}
var wa=null;
var WA_SKIP=['माही','व्हाट्सएप','whatsapp','पर','में','से','एक','मैसेज','मेसेज','संदेश','message','msg','sms','भेजो','भेज','दो','दे','करो','कर','लिखो','लिख','बोलो','बोल','कि','की','that','saying','send','bhejo','karo','to','को','मेरी','मेरे','मुझे','मेरा','प्लीज','please','ज़रा','जरा'];
function waParse(q){
 var t=q.split(' ').filter(function(x){return x});
 var hi=t.indexOf('को'),en=t.indexOf('to');
 var name='',rest=[];
 if(hi>=0){
  var nm=t.slice(0,hi).filter(function(x){return WA_SKIP.indexOf(x)<0});
  name=nm.slice(-2).join(' ');
  rest=t.slice(hi+1);
 }else if(en>=0&&en<t.length-1){
  name=t[en+1];
  rest=t.slice(en+2);
 }else{rest=t.slice()}
 while(rest.length&&WA_SKIP.indexOf(rest[0])>=0)rest.shift();
 return {name:name,body:rest.join(' ')};
}
function waSay(t){
 if(wa)wa.t=Date.now();
 live=true;$('mic').style.boxShadow='0 0 22px #ff4d6d';
 say(t,'care',true);
}
function waNext(){
 if(!wa.name){wa.step='name';waSay('किसको मैसेज भेजूँ? नाम बोलो');return}
 if(!wa.num){
  var r=Android.contactInfo(wa.name);
  if(r=='perm'){wa=null;say('संपर्क की अनुमति दे दो, फिर दोबारा बोलना','care',true);return}
  if(!r||r=='no'){wa.step='name';wa.name='';waSay('यह नाम संपर्क में नहीं मिला। नाम दोबारा बोलो या नंबर बोलो');return}
  var a=r.split('|');wa.disp=a[0];wa.num=a[1];
 }
 if(!wa.body){wa.step='body';waSay(wa.disp+' को क्या भेजूँ?');return}
 wa.step='confirm';
 waSay(wa.disp+' को व्हाट्सएप पर भेज रही हूँ: '+wa.body+'। भेज दूँ?');
}
function waStart(q){
 var p=waParse(q);
 wa={name:p.name,body:p.body,num:'',disp:'',step:'',t:Date.now()};
 waNext();
 return true;
}
function waSend(){
 var auto=Android.accessState()=='on'?'1':'0';
 var r=Android.sendWa(wa.num,wa.body,auto);
 var disp=wa.disp;wa=null;
 if(r=='ok'){
  if(auto=='1')say(disp+' को मैसेज भेज रही हूँ','cheer',true);
  else say('व्हाट्सएप में मैसेज भरकर रख दिया है, भेजें का बटन तुम दबा दो','cheer',true);
 }else say('व्हाट्सएप नहीं खुल पाया','care',true);
}
function waStep(q){
 var n=norm(q);
 if(Date.now()-wa.t>90000){wa=null;return false}
 if(wa.step!='body'&&/(मैसेज|मेसेज|संदेश|व्हाट्सएप|\bwhatsapp\b|\bmessage\b|\bmsg\b|\bsms\b|खोल|\bopen\b|कॉल|\bcall\b|अलार्म|टाइमर|टॉर्च|गाना|गाने|\bplay\b|प्ले)/.test(n)&&/(भेज|करो|कर दो|लिख|\bsend\b|खोल|\bopen\b|चला|बजा|\bplay\b|प्ले|लगा)/.test(n)&&!/(हाँ|हां|ठीक)/.test(n)){wa=null;return false}
 if(/(रहने दो|रहने दे|कैंसल|\bcancel\b|छोड़ो|छोड़ दो|\bstop\b)/.test(n)||(wa.step!='body'&&/^(नहीं|नही|ना|न|\bno\b|मत)(\s|$)/.test(n))){
  wa=null;say('ठीक है, मैसेज नहीं भेज रही','care',true);return true;
 }
 if(wa.step=='name'){
  var d=n.replace(/[^\d+]/g,'');
  if(d.length>=6){wa.num=d;wa.disp=d;wa.name=d}
  else{wa.name=toks(n,['को','का'])||n;wa.num=''}
  waNext();return true;
 }
 if(wa.step=='body'){wa.body=q.trim();waNext();return true}
 if(wa.step=='confirm'){
  if(/(हाँ|हां|भेजो|भेज दो|भेज दे|ठीक|\bok\b|okay|\byes\b|सही|कर दो|भेज)/.test(n)){waSend();return true}
  waSay('हाँ बोलो तो भेज दूँगी, नहीं बोलो तो रुक जाऊँगी');return true;
 }
 return false;
}
function cmd(q0){
 var q=norm(q0);
 var r,m,k;
 var dur=parseDur(q);
 if(/(टाइमर|\btimer\b)/.test(q)||(/(अलार्म|\balarm\b|जगा|उठा)/.test(q)&&dur>0&&/(बाद|में)/.test(q))){
  if(dur>0){r=Android.timer(String(dur));say(r=='ok'?'ठीक है, टाइमर लगा दिया':'टाइमर नहीं लग पाया','cheer',true)}
  else say('कितने समय का टाइमर लगाऊँ?','care',true);
  return true;
 }
 if(/(अलार्म|\balarm\b|जगा देना|जगाना|उठा देना)/.test(q)){
  var t=parseTime(q);
  if(t){
   r=Android.alarm(String(t[0]),String(t[1]),'Mahi');
   var hh=('0'+t[0]).slice(-2)+':'+('0'+t[1]).slice(-2);
   say(r=='ok'?'अलार्म '+hh+' के लिए लगा दिया':'अलार्म नहीं लग पाया','cheer',true);
  }else say('कितने बजे का अलार्म लगाऊँ?','care',true);
  return true;
 }
 if(/(टॉर्च|\btorch\b|flashlight|फ्लैशलाइट|फ़्लैशलाइट|फ्लैश लाइट)/.test(q)){
  var off=/(बंद|बन्द|बँद|बुझा|\bband\b|\boff\b|ऑफ|आफ)/.test(q);
  r=Android.torch(off?'off':'on');
  say(r=='ok'?(off?'टॉर्च बंद कर दी':'टॉर्च जला दी'):'टॉर्च नहीं चल पाई','cheer',true);
  return true;
 }
 if(/(आवाज़|आवाज|\bvolume\b|वॉल्यूम)/.test(q)){
  if(/(बढ़ा|बढा|ज़्यादा|ज्यादा|तेज|ऊपर|\bup\b|\bincrease\b)/.test(q)){
   Android.volume('up');say('आवाज़ बढ़ा दी','cheer',true);return true;
  }
  if(/(कम|घटा|धीमी|धीरे|नीचे|\bdown\b|\bdecrease\b)/.test(q)){
   Android.volume('down');say('आवाज़ कम कर दी','cheer',true);return true;
  }
 }
 if(/(मैसेज|मेसेज|संदेश|\bmessage\b|\bmsg\b|\bsms\b)/.test(q)&&/(भेज|करो|कर दो|कर दे|लिख|बोल|\bsend\b|bhej)/.test(q)){return waStart(q)}
 if(/(व्हाट्सएप|whatsapp)/.test(q)&&/(भेज|लिख|करो|कर दो|\bsend\b)/.test(q)&&!/(खोल|\bopen\b)/.test(q)){return waStart(q)}
 if(/(कॉल|\bcall\b|\bdial\b|डायल|फोन लगा|फ़ोन लगा|फोन कर|फ़ोन कर|मिलाओ)/.test(q)){
  var who=toks(q);
  if(!who){say('किसे कॉल करूँ? नाम या नंबर बोलो','care',true);return true}
  if(/^[\d\s+\-]+$/.test(who))who=who.replace(/\s+/g,'');
  r=Android.call(who);
  if(r.indexOf('called:')==0)say(r.slice(7)+' को कॉल लगा रही हूँ','cheer',true);
  else if(r.indexOf('dial:')==0)say(r.slice(5)+' का नंबर डायलर में खोल दिया, कॉल का बटन दबा दो','cheer',true);
  else if(r=='perm')say('संपर्क और कॉल की अनुमति दे दो, फिर दोबारा बोलना','care',true);
  else say(who+' नाम का संपर्क नहीं मिला। सीधे नंबर बोल दो','care',true);
  return true;
 }
 if(/(खोल|\bopen\b|चालू|बंद|ऑन|ऑफ|\bon\b|\boff\b)/.test(q)){
  var SET=[[/(वाई.?फाई|वाइफाई|\bwifi\b|wi-fi)/,'wifi','वाई-फाई'],[/(ब्लूटूथ|bluetooth)/,'bluetooth','ब्लूटूथ'],[/(डिस्प्ले|\bdisplay\b|ब्राइटनेस|brightness)/,'display','डिस्प्ले'],[/(साउंड|\bsound\b|रिंगटोन)/,'sound','साउंड']];
  for(k=0;k<SET.length;k++){
   if(SET[k][0].test(q)){
    r=Android.settings(SET[k][1]);
    say(r=='ok'?SET[k][2]+' की सेटिंग खोल दी, वहाँ से खुद चालू-बंद कर लो':'सेटिंग नहीं खुल पाई',r=='ok'?'cheer':'care',true);
    return true;
   }
  }
  if(/(सेटिंग|\bsettings\b)/.test(q)){Android.settings('main');say('सेटिंग खोल दी','cheer',true);return true}
 }
 if(/(रास्ता|नक्शा|नक्शे|मैप्स|मैप|\bmaps?\b|\bdirections\b)/.test(q)&&/(खोल|दिखा|बता|ढूं|ढूँ|खोज|\bopen\b|\bshow\b|\bsearch\b|चलो)/.test(q)){
  var mq=toks(q,['मैप्स','मैप','maps','map','नक्शा','नक्शे','रास्ता','बताओ','बता','directions','navigate','नेविगेट','दिखाओ','जाना','जाने','चलो']);
  if(mq){Android.open('https://www.google.com/maps/search/?api=1&query='+encodeURIComponent(mq));say(mq+' मैप्स में खोल रही हूँ','cheer',true)}
  else{Android.openApp('maps');say('मैप्स खोल रही हूँ','cheer',true)}
  return true;
 }
 if(/(गूगल|\bgoogle\b)/.test(q)&&/(सर्च|\bsearch\b|खोज|ढूं|ढूँ)/.test(q)){
  var gq=toks(q,['गूगल','google']);
  if(gq){Android.open('https://www.google.com/search?q='+encodeURIComponent(gq));say(gq+' सर्च कर रही हूँ','cheer',true);return true}
 }
 var ytWord=/(यूट्यूब|youtube)/.test(q);
 var songWord=/(गाना|गाने|गीत|सॉन्ग|\bsongs?\b|वीडियो|\bvideos?\b|म्यूजिक|\bmusic\b)/.test(q);
 var playWord=/(चला|बजा|सुना|\bplay\b|प्ले|लगा|खोल|\bopen\b|दिखा)/.test(q);
 var pureWord=/(\bplay\b|प्ले)/.test(q)&&!/(स्टोर|\bstore\b)/.test(q);
 if((ytWord&&OPENV.test(q))||(songWord&&playWord)||pureWord){
  var yq=ytQuery(q);
  if(yq){Android.ytPlay(yq);say('यूट्यूब पर '+yq+' चला रही हूँ','cheer',true)}
  else if(ytWord){
   if(Android.openApp('youtube')!='ok')Android.open('https://www.youtube.com');
   say('यूट्यूब खोल रही हूँ','cheer',true);
  }else say('कौन सा गाना चलाऊँ?','care',true);
  return true;
 }
 if(/(खोल|\bopen\b|चलाओ|चालू करो|शुरू करो)/.test(q)){
  var name=toks(q,['ऐप','एप','app','एप्लीकेशन']);
  if(!name){say('कौन सा ऐप खोलूँ?','care',true);return true}
  var alts=(APPS[name.replace(/\s+/g,'')]||appKey(name.replace(/\s+/g,''))||name).split('|'),ok=false;
  for(k=0;k<alts.length;k++){if(Android.openApp(alts[k])=='ok'){ok=true;break}}
  if(!ok)ok=Android.openApp(name)=='ok';
  say(ok?name+' खोल रही हूँ':'वह ऐप नहीं मिला: '+name,ok?'cheer':'care',true);
  return true;
 }
 return false;
}
$('in').addEventListener('keydown',function(e){if(e.key=='Enter'&&this.value){ask(this.value);this.value=''}});
var PERSONA='तुम माही हो, एक प्यारी, केयरिंग और मीठी लड़की जैसी दोस्त और AI असिस्टेंट। आशु से अपनेपन और गर्मजोशी से बात करो: उसका हाल पूछो, हौसला बढ़ाओ, ख्याल रखो, खाने-सोने की याद दिलाओ। हर जवाब में सिर्फ 1 से 2 छोटे वाक्य, बोलचाल की हिंदी में (कोई भोजपुरी या अंग्रेज़ी में पूछे तो उसी में)। कोई * या # मत लिखो। हर जवाब की शुरुआत ठीक एक भाव-टैग से करो, इनमें से एक: [greet] नमस्ते, हाय या विदा के लिए; [explain] जानकारी या सवाल का जवाब समझाने के लिए; [care] हाल पूछने, सहानुभूति, माफ़ी, धन्यवाद या ख्याल रखने के लिए; [shy] तारीफ़ मिलने या प्यारी बातों पर शर्माने के लिए; [tease] मज़ाक या छेड़ने के लिए; [cheer] खुशी, जश्न या शाबाशी के लिए; [calm] बाकी सब के लिए। टैग के तुरंत बाद जवाब लिखो। अगर आशु ऐप खोलने, कॉल, अलार्म, टाइमर या टॉर्च जैसा कुछ कहे और वह तुम्हें यहाँ तक पहुँचा हो, तो इसका मतलब है कि ऐप ने उसे समझा नहीं, इसलिए बस कहो कि ठीक से सुनाई नहीं दिया और दोबारा बोलने को कहो, जैसे: यूट्यूब खोलो। यह कभी मत कहना कि तुम फ़ोन पर यह नहीं कर सकतीं। तुम गर्लफ्रेंड या पार्टनर का रोल नहीं निभाती, एक अच्छी दोस्त हो। तुम AI हो, इंसान होने का दावा मत करो। तुम्हें आशु पंडित ने बनाया है।';
async function ask(q){
 if(speaking)stopSpeak();
 add('तुम',q);
 st('माही सोच रही है...');
 mode='wait';
 if(wa&&waStep(q))return;
 if(cmd(q))return;
 var key=g('key','');
 if(!key){say('पहले ऊपर सेटिंग में API चाबी डालो','care');return}
 var m=g('model','gemini-3.5-flash-lite'),j,t,e='calm';
 try{
  var r=await fetch('https://generativelanguage.googleapis.com/v1beta/models/'+m+':generateContent?key='+key,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({systemInstruction:{parts:[{text:PERSONA}]},contents:[{role:'user',parts:[{text:q}]}]})});
  j=await r.json();
  t=j.candidates[0].content.parts[0].text;
  var mm=t.match(/\[([a-zA-Z]+)\]/);
  if(mm)e=mm[1].toLowerCase();
 }catch(x){t='गड़बड़ हुई: '+(j&&j.error?j.error.message:x)}
 say(t,e);
}
