// Run with Node and Playwright Chromium. Inputs are unmodified Android UI renders.
const { chromium } = require('playwright')
const fs = require('node:fs')
const path = require('node:path')
const { pathToFileURL } = require('node:url')
const root = path.resolve(__dirname, '..')
const inputs = path.resolve(process.argv[2] || 'docs/media/0.9.0/screens')
const out = path.resolve(process.argv[3] || '.tools/campaign-090')
const asset = file => pathToFileURL(path.join(root, 'docs/media', file)).href
const screen = name => pathToFileURL(path.join(inputs, name + '.png')).href
const layouts = [[1920,1080],[1280,640],[1024,500],[1080,1350],[1080,1920]]
const stories = [
  ['readme','HOME','EFFICIENCY','header','','Open-source Android companion<br>for Genesis, Hyundai, and Kia.'],
  ['hero','HOME','EFFICIENCY','header','Home and<br>Efficiency','Home shows battery level and range.<br>Efficiency shows miles per kWh.'],
  ['efficiency','EFFICIENCY','EDIT_LEG','rise','Efficiency<br>history','The chart shows estimated miles per kWh<br>for the selected period.'],
  ['charging','CHARGING','LIMIT','fold','Charging<br>limits','On supported EVs, you can set separate<br>limits for AC and DC charging.'],
  ['climate','CLIMATE','PRESETS','reports','Climate<br>presets','Save a temperature and run time<br>for each preset.'],
  ['personalization','APPEARANCE','HOME_CONTROLS','rise','Appearance<br>and controls','Change the accent color and choose<br>which buttons appear on Home.'],
  ['health','HEALTH','TELEMETRY','header','Vehicle<br>status','The latest report includes tire pressure<br>and 12 V battery level when available.'],
  ['units','UNITS','SETTINGS','fold','Units and<br>region','Choose units for distance, temperature,<br>tire pressure and efficiency.'],
  ['login','LOGIN','LOCKED','reports','Sign in and<br>app lock','Use your account to sign in.<br>App lock uses your phone’s security.'],
  ['selection','SELECT','ADD','rise','Vehicle<br>selection','Choose a vehicle or refresh the list<br>from your account.'],
  ['garage','MANAGE','VEHICLE','fold','Manage<br>garage','Set a nickname and choose a model<br>and paint color for the illustration.'],
  ['activity','CONFIRM','ACTIVITY','header','Unlock and<br>Activity','Check the vehicle before you confirm.<br>Activity lists recent requests.'],
  ['cameras','SURROUND_VIEW','HEALTH','reports','Location and<br>cameras','Vehicle Status includes location.<br>Camera access depends on the vehicle.'],
  ['presets','EDIT_PRESET','PRESETS','fold','Edit a preset','Choose the temperature, run time<br>and defrost options.'],
  ['schedule','SCHEDULES','EDIT_SCHEDULE','rise','Climate<br>schedules','Choose a time and the days<br>you want the schedule to run.'],
  ['timer','DELAY','NOTIFICATIONS','header','Delay and<br>alerts','Set a one-time delay for climate.<br>Choose which alerts appear.'],
  ['boost','BOOST','CHARGING','reports','Trip Boost','Trip Boost sets the AC limit to 100%<br>until 6 AM.'],
  ['widgets','WIDGET_SETUP','WIDGETS','fold','Android<br>widgets','Choose a vehicle for each widget<br>or follow the active vehicle.'],
  ['about','ABOUT','SETTINGS','rise','About and<br>updates','See the installed version and check<br>GitHub for a newer release.']
]

function layout([id,front,back,bg,title,copy],w,h){
  const tall = h>w, story = h/w>1.6
  return `<!doctype html><meta charset="utf-8"><style>
  *{box-sizing:border-box}body{margin:0;background:#090a0c;color:#f8f6f2;font-family:"Segoe UI",Arial,sans-serif;overflow:hidden}
  main{position:relative;width:100vw;height:100vh;overflow:hidden;background:linear-gradient(105deg,#07080b9c,transparent 76%),url("${asset('obsidian-'+bg+'.jpg')}") center/cover}
  .brand{position:absolute;left:6.1vw;top:9%;width:24vw}
  article{position:absolute;left:6.8vw;top:27%;z-index:3}
  h1{font-size:5.65vw;line-height:1.045;letter-spacing:-.29vw;font-weight:350;margin:0}
  h1{color:#ebcea8}
  p{font-size:1.65vw;line-height:1.48;color:#e3e1dd;margin:2vw 0 0}
  footer{position:absolute;z-index:4;bottom:8%;left:6.8vw;font:600 1vw "Segoe UI",sans-serif;letter-spacing:.19vw;color:#ebca9f;display:flex;align-items:center;gap:1vw}
  footer:before{content:"";height:1px;width:3vw;background:#d8b992}
  figure{margin:0;position:absolute;padding:.42vw;border-radius:2.1vw;background:linear-gradient(130deg,#e1c8ac,#534a40 16%,#17181b 48%,#a9947a 86%,#343130);box-shadow:0 1.8vw 3vw #000a,0 0 0 .08vw #000}
  figure img{display:block;width:100%;border-radius:1.75vw;outline:.24vw solid #060608}
  .front{width:40vh;left:51%;top:7%}
  .back{width:35vh;right:4.5%;top:13%}
  ${tall?`
  main{background-image:linear-gradient(#06080ac9,transparent 75%),url("${asset('obsidian-'+bg+'.jpg')}")}
  .brand{width:42vw;top:4%;left:6vw}
  article{top:${story?12:11}%;left:7vw}
  h1{font-size:${story?10:8.4}vw;letter-spacing:-.4vw}
  p{font-size:${story?3.35:2.8}vw;margin-top:2.3vw}
  footer{top:4.8%;bottom:auto;left:auto;right:6vw;font-size:1.48vw}
  .front{width:${story?46:33}vw;top:${story?38:40}%;left:${story?5:17}%}
  .back{width:${story?40:29}vw;top:${story?42:43}%;right:${story?5:17}%}
  figure{padding:.7vw;border-radius:3.5vw}figure img{border-radius:3vw;outline-width:.4vw}`:''}
  ${id==='readme'?`
  .brand{left:${tall?6:4}vw;top:${tall?9:36}%;width:${tall?88:44}vw}
  article{left:${tall?8:5.2}vw;top:${tall?17:49}%}
  p{margin:0;font-size:${tall?3.7:2.1}vw;font-weight:350;line-height:1.4;color:#ebcea8}
  footer{left:${tall?'auto':'5.2vw'}}
  `:''}
  </style><main><img class="brand" alt="OpenGenesis" src="${asset('wordmark.svg')}">
  <article><h1>${title}</h1><p>${copy}</p></article>
  <footer>APP 0.9.0 &nbsp; / &nbsp; SAMPLE DATA</footer>
  <figure class="back"><img src="${screen(back)}"></figure>
  <figure class="front"><img src="${screen(front)}"></figure></main>`
}

async function render(){
  fs.mkdirSync(out,{recursive:true})
  const browser=await chromium.launch()
  try {
    const page=await browser.newPage()
    for(const item of stories){
      if(process.env.STORY && item[0]!==process.env.STORY) continue
      for(const [width,height] of (process.env.GALLERY_ONLY ? layouts.slice(0,1) : layouts)){
        const base=path.join(out,item[0]+'-'+width+'x'+height)
        fs.writeFileSync(base+'.html',layout(item,width,height))
        await page.setViewportSize({width,height})
        await page.goto(pathToFileURL(base+'.html').href)
        await page.evaluate(async()=>{
          await document.fonts.ready
          await Promise.all([...document.images].map(i=>i.decode()))
          const bg=new Image()
          bg.src=getComputedStyle(document.querySelector('main')).backgroundImage.match(/url\("([^"]+)"\)/)[1]
          await bg.decode()
          const bounds=selector=>document.querySelector(selector).getBoundingClientRect()
          if(bounds('.front').right>bounds('.back').left) throw Error('Screens overlap')
          if(bounds('article').right>bounds('.front').left && bounds('article').bottom>bounds('.front').top)
            throw Error('Text overlaps screen')
          for(const node of document.querySelectorAll('article,figure,footer')){
            const r=node.getBoundingClientRect()
            if(r.bottom>innerHeight || r.right>innerWidth) throw Error('Layout exceeds canvas')
          }
        })
        await page.screenshot({path:base+'.jpg',quality:96})
      }
    }
  } finally { await browser.close() }
}
render().catch(e=>{console.error(e);process.exitCode=1})
