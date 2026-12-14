'use strict';
const $ = id=>document.getElementById(id);
let token='', active=false, generation=0, replyTo=null, signature='';
const statuses={queued:'대기',running:'진행',done:'완료',cancelled:'취소'};
const kinds={chat:'대화',assignment:'업무 요청',claimed:'시작',result:'결과',cancelled:'취소'};
function node(tag,text){const n=document.createElement(tag);n.textContent=text;return n;}
async function request(op,args={}){
  const r=await fetch('/room',{method:'POST',headers:{'Authorization':'Bearer '+token,'Content-Type':'application/json'},body:JSON.stringify({op,args})});
  const payload=await r.json();
  if(!r.ok)throw new Error(payload.error || '연결 실패');
  return payload;
}
function chooseReply(m){
  replyTo=m.id;
  $('recipient').value='';
  $('reply-label').textContent='#'+m.id+' @'+m.sender+'에게 답글';
  $('reply-bar').hidden=false;
  $('body').focus();
}
function clearReply(){
  replyTo=null;
  $('reply-bar').hidden=true;
}
function render(x){
  const fresh=JSON.stringify(x);
  if(fresh===signature)return;
  signature=fresh;
  $('members').textContent='참여자: '+x.participants.map(n=>'@'+n).join(' · ');
  const feed=$('feed'), nearBottom=feed.scrollHeight-feed.scrollTop-feed.clientHeight<45;
  feed.replaceChildren(...x.messages.map(m=>{
    const row=node('article','');
    row.append(node('strong','@'+m.sender),node('small','  #'+m.id+' · '+(kinds[m.kind]||m.kind)+(m.task?' · 업무 #'+m.task:'')));
    if(m.reply_to)row.append(node('small',' · #'+m.reply_to+' 답글'));
    row.append(node('p',m.body));
    const reply=node('button','답글');
    reply.className='secondary';
    reply.type='button';
    reply.addEventListener('click',()=>chooseReply(m));
    row.append(reply);
    return row;
  }));
  if(nearBottom)feed.scrollTop=feed.scrollHeight;
  const chooser=$('recipient'), previous=chooser.value;
  chooser.replaceChildren(new Option('일반 대화',''),...x.participants.filter(n=>n!==x.me).map(n=>new Option('@'+n+'에게 업무 배정',n)));
  if([...chooser.options].some(o=>o.value===previous))chooser.value=previous;
  $('tasks').replaceChildren(...[...x.tasks].reverse().map(t=>{
    const row=node('article',''), brief=t.brief;
    row.append(node('strong','#'+t.id+' '+statuses[t.status]),node('small','  @'+t.recipient+(t.parent?' · 상위 #'+t.parent:'')),node('p',brief));
    if(['queued','running'].includes(t.status)){
      const btn=node('button','업무 취소');btn.className='secondary';
      btn.addEventListener('click',()=>perform('cancel',{id:t.id}));row.append(btn);
    }
    return row;
  }));
}
async function refresh(){
  const current=++generation;
  const next=await request('snapshot');
  if(current===generation){render(next);$('error').textContent='';}
}
async function perform(op,args){
  try{await request(op,args);await refresh();return true;}
  catch(e){$('error').textContent=e.message;return false;}
}
$('login').addEventListener('submit',async e=>{
  e.preventDefault();token=$('token').value.trim();
  try{await refresh();active=true;$('room').hidden=false;$('login').hidden=true;$('token').value='';$('status').textContent='비공개 작업실 연결됨';}
  catch(err){token='';$('error').textContent=err.message;}
});
$('reply-reset').addEventListener('click',clearReply);
$('recipient').addEventListener('change',()=>{if($('recipient').value)clearReply();});
$('composer').addEventListener('submit',async e=>{
  e.preventDefault();const body=$('body'), to=$('recipient').value, btn=e.currentTarget.querySelector('button');
  btn.disabled=true;
  const text=body.value.trim();
  if(!text){btn.disabled=false;return;}
  const args=to?{to,text}:replyTo?{text,reply_to:replyTo}:{text};
  try{if(await perform(to?'assign':'say',args)){body.value='';clearReply();}}
  finally{btn.disabled=false;}
});
setInterval(()=>{if(active)refresh().catch(()=>{$('status').textContent='작업실 연결 확인 필요';});},2500);
