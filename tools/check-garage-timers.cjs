/** Run with Playwright installed. Pass the demo base URL to check a local server. */
const {chromium} = require("playwright");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

async function verify(page) {
  const url = new URL(process.argv[2] || "https://mentallyquill.github.io/OpenGenesis/");
  url.hash = "garage";
  await page.goto(url.href);
  await page.waitForSelector(".vin-card");
  const rows = fs.readFileSync(path.join(__dirname,"../owner/src/main/assets/fleet/powertrains.tsv"),"utf8");
  const expected = Object.fromEntries(rows.trim().split(/\r?\n/).map(row => {
    const [id,year,drives] = row.split("\t");
    return [id+"|"+year,drives.split(",")];
  }));
  assert.deepEqual(await page.evaluate(()=>FLEET_POWERTRAINS),expected);
  const generations = await page.evaluate(()=>FLEET_MODELS.filter(m=>m.first).flatMap(m=>
    Array.from({length:m.last-m.first+1},(_,i)=>[m.id,fleetIdForModelYear(m.id.startsWith("H")?"Hyundai":"Kia",m.name,m.first+i)])));
  for (const [id,actual] of generations) assert.equal(actual,id);
  await page.locator(".vin-card").first().click();
  await page.locator('[data-brand="Kia"]').click();
  const choose = (field,value)=>page.locator("select[data-"+field+"]").selectOption(value,{force:true});
  await choose("model","Niro");
  await choose("year","2022");
  assert.equal(await page.evaluate(()=>editCar().fleetId),"K11");
  await choose("year","2023");
  assert.equal(await page.evaluate(()=>editCar().fleetId),"K12");
  assert.equal(await page.locator("[data-next]").isDisabled(),true);
  await choose("model","EV6");
  await choose("year","2025");
  assert.equal(await page.evaluate(()=>editCar().drive),"EV");
  assert.equal(await page.locator("[data-drive]").count(),0);
  await page.evaluate(()=>navigate("climate"));
  const quick = page.locator('[data-timer-ruler="delay"]');
  await quick.focus();
  await page.keyboard.press("End");
  await page.keyboard.press("ArrowLeft");
  assert.equal(await quick.getAttribute("aria-valuenow"),"45");
  await page.locator('[data-act="climate"]').click();
  assert.equal(await page.evaluate(()=>state.prewarm.activeTimer.totalSec),2700);
  await page.locator('[data-pw-timer="0"]').click();
  assert.equal(await page.evaluate(()=>state.prewarm.activeTimer),null);
  await page.evaluate(()=>{state.editPresetId=state.presets[0].id; navigate("preset_edit")});
  const preset = page.locator('[data-timer-ruler="preset-delay"]');
  await preset.focus();
  await page.keyboard.press("End");
  await page.keyboard.press("ArrowLeft");
  assert.equal(await preset.getAttribute("aria-valuenow"),"115");
  assert.equal(await page.evaluate(()=>getPresetById(state.editPresetId).delayMin),115);
}
(async()=>{
  const browser = await chromium.launch();
  try {
    const page = await browser.newPage({viewport:{width:360,height:740}});
    page.setDefaultTimeout(10000);
    const errors = [];
    page.on("pageerror",e=>errors.push(e.message));
    await verify(page);
    assert.deepEqual(errors,[]);
    console.log("Garage and timer checks passed");
  } finally { await browser.close(); }
})().catch(error=>{console.error(error);process.exitCode=1});
