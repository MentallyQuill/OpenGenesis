// Browser counterpart of CalendarRule.kt. Day numbers represent local civil dates,
// so crossing a daylight-saving boundary never shifts the alternating week.
const dayNumber = d => Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 86400000;
function localDay(n, minutes = 0) {
  const d = new Date(n * 86400000);
  return new Date(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate(), 0, minutes);
}
const sunday = n => n - localDay(n).getDay();
const dateText = (d, options) => d.toLocaleDateString('en-US', options);
const clockText = d => d.toLocaleTimeString('en-US', {hour:'numeric', minute:'2-digit'});
const weekdays = ['Sun','Mon','Tue','Wed','Thu','Fri','Sat'];
const frequencies = ['Weekly','Alternating','Monthly'];
const freshRule = () => ({mode:0, cells:[[],null,null,[]], anchor:null, last:false, once:false, exceptions:{}});
let scheduleDraft, schedulePresetReturn, previewMonth, confirmScheduleDelete;
const scheduleUndo = [];
function regularDay(r,n) {
  const d = localDay(n), day = d.getDay();
  if (r.mode === 3) return r.cells[3].includes(d.getDate()) || (r.last && localDay(n+1).getDate() === 1);
  const row = r.mode === 0 ? 0 : r.mode === 1 ? Math.abs((sunday(n)-r.anchor)/7)%2 :
    Math.floor((localDay(n-day).getDate()-1)/7);
  return r.cells[r.mode].includes(row*7+day);
}
function upcoming(s, now = new Date()) {
  const r = s.rule, today = dayNumber(now);
  if (!r.once && !r.cells[r.mode].length && !(r.mode===3 && r.last)) {
    const n = Object.keys(r.exceptions).map(Number).filter(k=>r.exceptions[k] && localDay(k,s.minutes)>now).sort((a,b)=>a-b)[0];
    return n == null ? null : localDay(n,s.minutes);
  }
  for (let n=today;n<=today+730;n++) {
    const d=localDay(n,s.minutes);
    if (d>now && (r.once || (r.exceptions[n] ?? regularDay(r,n)))) return d;
  }
  return null;
}
function patternLabel(r) {
  if (r.once) return 'Once';
  const cells=[...r.cells[r.mode]].sort((a,b)=>a-b);
  const days=row=>{
    const ids=cells.filter(i=>Math.floor(i/7)===row).map(i=>i%7);
    return ids.length===7?'Daily':ids.join()==='1,2,3,4,5'?'Weekdays':ids.join()==='0,6'?'Weekends':ids.map(i=>weekdays[i]).join(' · ');
  };
  const added=Object.keys(r.exceptions).filter(k=>r.exceptions[k]), skipped=Object.keys(r.exceptions).length-added.length;
  let label = r.mode===3 ? [...cells,...(r.last?['Last day']:[])].join(', ') :
    r.mode===0 ? days(0) : (r.mode===1?['Week A','Week B']:['1st','2nd','3rd','4th','5th'])
      .map((v,i)=>days(i)?v+' · '+days(i):'').filter(Boolean).join('\n');
  if (r.mode===3 && label) label='Every month · '+label;
  if (!label) return added.length===1?'Once on '+dateText(localDay(+added[0]),{month:'short',day:'numeric',year:'numeric'}):
    added.length?added.length+' individual dates':r.mode===3?'Choose dates to repeat each month':'Choose days to repeat';
  return [label,added.length?added.length+' extra date'+(added.length===1?'':'s'):'',skipped?skipped+' skipped':''].filter(Boolean).join('\n');
}
function scheduleOverview() {
  const list=state.prewarm.schedules.map(s=>({s,p:getPresetById(s.presetId),next:s.enabled&&getPresetById(s.presetId)?upcoming(s):null}))
    .sort((a,b)=>(a.next?.getTime()??Infinity)-(b.next?.getTime()??Infinity));
  const next=list[0]?.next, delta=next && dayNumber(next)-dayNumber(new Date());
  const day=next && (['Today','Tomorrow'][delta] || dateText(next,{weekday:'long'}));
  const summary=next?'Next · '+day+' at '+clockText(next):!list.length?'':list.some(x=>!x.p)?'Choose a preset':
    list.length===1?'1 schedule · Paused':list.length+' schedules · All paused';
  return {list,summary,p:next && list[0].p};
}
const scheduleGlyph='<svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><rect x="3" y="5" width="18" height="16" rx="3"/><path d="M7 3v4m10-4v4M3 10h18m-14 4h3m3 0h3m-9 3h3"/></svg>';
const schedulePlus='<button class="hdr-icon sc-accent" aria-label="New schedule" data-sc="new">＋</button>';
function scheduleHome() {
  const {list,summary,p}=scheduleOverview();
  return `<div class="lux-card sc-row"><button class="sc-main" ${list.length?'data-nav="prewarm"':'data-sc="new"'}>
    <span style="color:${p?C.accent:'#C2C7CD'}">${scheduleGlyph}</span><span><b>Schedules</b>
    ${summary?`<small class="${p?'sc-accent':''}">${summary}</small>`:''}
    ${p?`<small>${garageText(p.name)} · ${fmtTemp(p.temp)}</small>`:''}</span></button>${schedulePlus}</div>`;
}
function scHeader(title,back,end) {
  return `<div class="sc-line"><button data-nav="${back}" class="hdr-icon" aria-label="Back">${I.back}</button><b>${title}</b>${end||'<span class="w-9"></span>'}</div>`;
}
function renderPreWarmScreen() {
  const {list,summary,p}=scheduleOverview();
  return `<div class="sc">${scHeader('Schedules','home',schedulePlus)}
    ${!list.length?`<button data-sc="new" class="lux-card sc-empty">${scheduleGlyph}<b>No schedules yet</b><small>Schedule your cabin climate before you leave.</small><b class="sc-accent">+ Create schedule</b></button>`:
    `<div class="sc-accent">${summary}</div>${list.map(({s,p:preset},i)=>`<div class="lux-card sc-row">
      <button class="sc-main" data-sc="edit" data-id="${s.id}"><span><strong class="${i===0&&p?'sc-accent':''}">${clockText(localDay(0,s.minutes))}</strong>
      <small>${patternLabel(s.rule)}</small><small>${preset?garageText(preset.name)+' · '+fmtTempUnit(preset.temp):'Choose a preset'}</small></span></button>
      <button role="switch" aria-checked="${s.enabled}" data-sc="toggle" data-id="${s.id}" aria-label="Enable schedule">${renderSwitch(s.enabled&&!!preset)}</button></div>`).join('')}
      <button class="lux-cta-champagne h-12" data-sc="new">+ Add schedule</button>`}</div>`;
}
function scheduleWheel(label,values,index) {
  return `<div class="sc-wheel" aria-label="${label}" data-wheel="${label}" tabindex="0" role="spinbutton" aria-valuetext="${values[index]}">
    ${[-1,0,1].map(i=>`<button tabindex="-1" data-wheel-step="${i}">${values.length===2?values[index+i]||'':values[(index+i+values.length)%values.length]}</button>`).join('')}</div>`;
}
function calendarGrid(r) {
  const today=dayNumber(new Date()), mode=r.mode, cells=r.cells[mode];
  const rows=mode===0?['']:mode===1?['A','B','A','B']:['1st','2nd','3rd','4th','5th'];
  const cell=(key,name,on,skip=false,disabled=false)=>`<button data-cell="${key}" aria-pressed="${on}" ${disabled?'disabled':''} class="${skip?'sc-skip':''}">${name}</button>`;
  const pattern=mode===3?Array.from({length:31},(_,i)=>cell(i+1,i+1,cells.includes(i+1))).join(''):
    rows.map((label,row)=>(label?`<small>${label}</small>`:'')+weekdays.map((day,i)=>{
      const key=(row% (mode===1?2:5))*7+i;
      return cell(key,day.slice(0,2),cells.includes(key));
    }).join('')).join('');
  const phase=mode===1?Math.abs((sunday(today)-r.anchor)/7)%2:0;
  let html=`<div class="sc-grid ${mode===1||mode===2?'sc-rows':''}" data-grid="pattern">${pattern}</div>`;
  if(mode===1) html+=`<small class="sc-accent">This week · ${rows[phase]}　 Next week · ${rows[1-phase]}</small>`;
  if(mode===3) html+=`<button data-sc="last" class="sc-line">Last day of the month ${renderSwitch(r.last)}</button>`;
  return html;
}
function datePreview(s) {
  const r=s.rule, next=upcoming(s), d=previewMonth;
  const label=next?'Next run '+dateText(next,{weekday:'short',month:'short',day:'numeric'})+' at '+clockText(next):'Choose individual dates';
  let html=`<button class="sc-line sc-accent" data-sc="preview"><span>${label}</span><span>${d?'Hide ⌃':'Preview ⌄'}</span></button>`;
  if (!d) return html;
  const start=dayNumber(d), count=new Date(d.getFullYear(),d.getMonth()+1,0).getDate();
  return html+`<div class="sc-line"><button data-sc="prev" aria-label="Previous month">‹</button>${dateText(d,{month:'long',year:'numeric'})}<button data-sc="next" aria-label="Next month">›</button></div>
    <div class="sc-grid" data-grid="dates">${weekdays.map(x=>'<small>'+x.slice(0,2)+'</small>').join('')}${'<span></span>'.repeat(d.getDay())}
    ${Array.from({length:count},(_,i)=>{
      const n=start+i, on=r.exceptions[n]??regularDay(r,n);
      return `<button data-cell="${n}" aria-pressed="${on||!!(r.once&&next&&dayNumber(next)===n)}" class="${dayNumber(new Date())===n?'sc-today ':''}${r.exceptions[n]===false?'sc-skip':''}" ${localDay(n,s.minutes)<=new Date()?'disabled':''}>${i+1}</button>`;
    }).join('')}</div><small>Paint dates to add or skip individual runs.</small>`;
}
function scheduleEditor() {
  const s=scheduleDraft, r=s.rule, mode=r.mode, h=Math.floor(s.minutes/60);
  const range=n=>Array.from({length:n},(_,i)=>i);
  const empty=!r.once&&!r.cells[mode].length&&!(mode===3&&r.last)&&!Object.values(r.exceptions).includes(true);
  return `<div class="sc">
    ${scHeader(s.id?'Edit schedule':'New schedule',s.origin,s.id?`<button class="hdr-icon" aria-label="Delete schedule" data-sc="delete">${I.trash(19)}</button>`:'')}
    <div class="sc-clock">${scheduleWheel('Hour',range(12).map(i=>i+1),(h+11)%12)}:
    ${scheduleWheel('Minute',range(60).map(i=>('0'+i).slice(-2)),s.minutes%60)}
    ${scheduleWheel('Period',['AM','PM'],h>=12?1:0)}</div>
    <div class="sc-panel">
      <div class="sc-line"><b>Repeat</b><span>${scheduleUndo.length?'<button data-sc="undo" class="sc-accent">↶ Undo</button>':''}
      ${!empty?'<button data-sc="clear">Clear</button>':''}</span></div>
      <div class="og-seg grid-cols-3">${frequencies.map((f,i)=>`<button data-sc="mode" data-index="${i}" class="og-seg-btn ${Math.min(2,mode)===i?'is-active':''}">${f}</button>`).join('')}</div>
      ${mode>=2?`<div class="sc-line">By ${mode===3?'date':'week'} <button class="sc-accent" data-sc="by">Switch to ${mode===3?'weeks':'dates'}</button></div>`:''}
      ${calendarGrid(r)}
      <div style="white-space:pre-line">${r.once?'Run once at the next available time':patternLabel(r)}</div>
      ${empty?'<button class="sc-accent" data-sc="once">Run once at the selected time</button>':''}
      ${datePreview(s)}
      ${mode?'<small>'+['','Matching rows repeat together, even across months.','The first week begins on the first Sunday of each month.','Shorter months skip dates they don’t have.'][mode]+'</small>':''}
    </div>
    <b>Climate preset</b>
    ${state.presets.map(p=>`<div class="sc-row lux-card">
      <button class="sc-main" data-sc="preset" data-id="${p.id}" role="radio" aria-checked="${p.id===s.presetId}">
      <span class="sc-accent" style="font-size:21px">${p.id===s.presetId?'◉':'○'}</span><span><b>${garageText(p.name)}</b>
      <small>${fmtTempUnit(p.temp)} · ${p.extended?20:10} min</small><span class="flex gap-2">${renderPresetMicroIcons(p)}</span></span></button>
      <button class="hdr-icon sc-accent" data-edit-preset="${p.id}" aria-label="Edit preset">✎</button></div>`).join('')||'Create a preset in Presets before scheduling climate.'}
    <button class="lux-cta-champagne h-12" data-sc="save" ${upcoming(s)&&getPresetById(s.presetId)?'':'disabled'}>${s.id?'Save changes':'Create schedule'}</button>
    ${confirmScheduleDelete?`<div class="sc-overlay"><div role="dialog" aria-modal="true"><b>Delete schedule?</b><p>${clockText(localDay(0,s.minutes))} · ${patternLabel(r)}</p>
      <button data-sc="cancel">Cancel</button><button data-sc="remove" class="sc-accent">Delete</button></div></div>`:''}
  </div>`;
}
function bindSchedules(layer) {
  const refresh=rerenderCurrentScreenInPlace;
  const checkpoint=()=>{
    scheduleUndo.push(structuredClone(scheduleDraft.rule));
    if(scheduleUndo.length>30) scheduleUndo.shift();
  };
  layer.querySelectorAll('[data-sc]').forEach(button=>button.onclick=()=>{
    const {sc,id,index}=button.dataset, list=state.prewarm.schedules;
    const item=list.find(x=>x.id===id);
    const s=scheduleDraft, r=s?.rule;
    switch(sc) {
      case 'new': case 'edit':
        scheduleUndo.length=0; previewMonth=null; confirmScheduleDelete=false;
        scheduleDraft={...(item?structuredClone(item):{minutes:540,rule:freshRule(),enabled:true,presetId:state.presets[0]?.id}),origin:state.route};
        scrollPositions.delete('schedule_edit');
        return navigate('schedule_edit');
      case 'toggle':
        if (!getPresetById(item.presetId)) return commandNotice('Choose a preset');
        item.enabled=!item.enabled; break;
      case 'preset': s.presetId=id; break;
      case 'mode': case 'by': {
        if(sc==='mode'&&+index===Math.min(2,r.mode)) return;
        checkpoint();
        r.mode=sc==='by'?(r.mode===3?2:3):+index;
        r.cells[r.mode]??=[...r.cells[0]];
        if(r.mode===1) r.anchor??=sunday(dayNumber(new Date()));
        r.once=false; previewMonth=null; break;
      }
      case 'last': checkpoint(); r.once=false; r.last=!r.last; break;
      case 'undo': s.rule=scheduleUndo.pop(); break;
      case 'clear': case 'once': checkpoint(); s.rule=freshRule(); s.rule.once=sc==='once'; previewMonth=null; break;
      case 'preview': {
        const d=new Date();
        previewMonth=previewMonth?null:new Date(d.getFullYear(),d.getMonth(),1); break;
      }
      case 'prev': case 'next': previewMonth.setMonth(previewMonth.getMonth()+(sc==='next'?1:-1)); break;
      case 'delete': case 'cancel': confirmScheduleDelete=sc==='delete'; break;
      case 'remove': list.splice(list.findIndex(x=>x.id===s.id),1); confirmScheduleDelete=false; return navigate('prewarm');
      case 'save': {
        if(!upcoming(s)||!getPresetById(s.presetId)) return;
        const {origin,...saved}=s;
        if(s.id) list[list.findIndex(x=>x.id===s.id)]=saved;
        else list.push({...saved,id:'s_'+Date.now()});
        return navigate(origin);
      }
    }
    refresh();
  });
  layer.querySelectorAll('[data-wheel]').forEach(w=>{
    const name=w.dataset.wheel;
    function change(steps) {
      if(!steps) return;
      const s=scheduleDraft, h=Math.floor(s.minutes/60), m=s.minutes%60;
      if(name==='Minute') s.minutes=60*h+((m+steps)%60+60)%60;
      if(name==='Hour') s.minutes=720*Math.floor(h/12)+60*(((h+steps)%12+12)%12)+m;
      if(name==='Period') s.minutes=s.minutes%720+(steps>0?720:0);
      refresh();
      layer.querySelector('[data-wheel="'+name+'"]').focus({preventScroll:true});
    }
    w.onwheel=e=>{e.preventDefault();change(Math.sign(e.deltaY))};
    w.onkeydown=e=>{if(['ArrowUp','ArrowDown'].includes(e.key)){e.preventDefault();change(e.key==='ArrowUp'?-1:1)}};
    w.onpointerdown=e=>{
      const y=e.clientY,step=Number(e.target.dataset.wheelStep)||0;
      w.setPointerCapture(e.pointerId);
      w.onpointerup=end=>change(Math.abs(y-end.clientY)>12?Math.sign(y-end.clientY)*Math.max(1,Math.round(Math.abs(y-end.clientY)/36)):step);
    };
  });
  const strip=layer.querySelector('.sc-panel .og-seg');
  if(strip) strip.onpointerdown=e=>{
    const start=e.clientX;
    strip.onpointerup=end=>{
      if(Math.abs(end.clientX-start)<10) return;
      const rect=strip.getBoundingClientRect();
      strip.children[Math.max(0,Math.min(2,Math.floor((end.clientX-rect.left)*3/rect.width)))].click();
    };
  };
  layer.querySelectorAll('[data-grid]').forEach(grid=>{
    const dates=grid.dataset.grid==='dates', r=scheduleDraft.rule;
    function stroke(first,e) {
      if(!first||first.disabled) return;
      checkpoint();
      const on=first.getAttribute('aria-pressed')!=='true';
      r.once=false;
      function paint(cell) {
        if(!cell||cell.disabled||!grid.contains(cell)) return;
        const n=+cell.dataset.cell;
        if(dates) {
          if(regularDay(r,n)===on) delete r.exceptions[n]; else r.exceptions[n]=on;
        } else {
          const values=new Set(r.cells[r.mode]);
          if(on) values.add(n); else values.delete(n);
          r.cells[r.mode]=[...values];
        }
        grid.querySelectorAll('[data-cell="'+n+'"]').forEach(b=>b.setAttribute('aria-pressed',String(on)));
      }
      paint(first);
      if(!e) return refresh();
      grid.setPointerCapture(e.pointerId);
      grid.onpointermove=move=>paint(document.elementFromPoint(move.clientX,move.clientY)?.closest('[data-cell]'));
      grid.onpointerup=grid.onpointercancel=refresh;
    }
    grid.onpointerdown=e=>stroke(e.target.closest('[data-cell]'),e);
    grid.onclick=e=>{if(!e.detail) stroke(e.target.closest('[data-cell]'))};
  });
}
// Only simulate runs in this tab. Never contact a vehicle or replay missed commands.
let lastScheduleMinute=Math.floor(Date.now()/60000);
function runSchedules() {
  const minute=Math.floor(Date.now()/60000);
  if(minute===lastScheduleMinute) return;
  lastScheduleMinute=minute;
  const now=new Date(minute*60000);
  for(const s of state.prewarm.schedules) {
    if(!s.enabled||s.minutes!==now.getHours()*60+now.getMinutes()) continue;
    const r=s.rule,n=dayNumber(now);
    if(!r.once && !(r.exceptions[n]??regularDay(r,n))) continue;
    const p=getPresetById(s.presetId);
    if(!p||activeCar().climate==='Absent') continue;
    if(r.once||!upcoming(s,now)) s.enabled=false;
    if(state.pendingAction) continue;
    activeCar().temp=p.temp;
    state.climateOpts={...p,seats:[...(p.seats||[0,0,0,0])]};
    enforceEquipment(activeCar(),state.climateOpts);
    state.activePresetId=p.id;
    state.climateState=p.extended?'extended_queued':'running';
    state.climateTotalSec=state.climateRemainSec=p.extended?1200:600;
    commandNotice('Climate started');
    break;
  }
  if(['home','prewarm','climate','schedule_edit'].includes(state.route)) rerenderCurrentScreenInPlace();
}
