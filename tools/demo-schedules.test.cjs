// Run with node --test tools/demo-schedules.test.cjs
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const vm = require('node:vm');
const calendars = {};
vm.runInNewContext(readFileSync(join(__dirname, '../docs/schedules.js'), 'utf8'), calendars);
const {upcoming, regularDay} = calendars;
const rule = () => vm.runInNewContext('freshRule()', calendars);
const date = (month,day,hour=0) => new Date(2027,month-1,day,hour);
const day = (month,d) => Date.UTC(2027,month-1,d)/86400000;

test('alternating weeks cross months, exceptions override the template',()=>{
  const r=rule();
  r.mode=1; r.anchor=day(1,24); r.cells[1]=[1,9];
  assert(regularDay(r,day(1,25)));
  assert(!regularDay(r,day(2,1)));
  assert(regularDay(r,day(2,2)));
  r.exceptions[day(2,2)]=false;
  r.exceptions[day(2,3)]=true;
  assert.equal(+upcoming({rule:r,minutes:540},date(2,1)),+date(2,3,9));
});
test('monthly weeks start on Sunday and carry into the next month',()=>{
  const r=rule();
  r.mode=2; r.cells[2]=[29];
  assert(regularDay(r,day(2,1)));
  assert(!regularDay(r,day(2,8)));
});
test('missing month dates skip while last day follows February',()=>{
  const r=rule();
  r.mode=3; r.cells[3]=[31];
  const s={rule:r,minutes:540};
  assert.equal(+upcoming(s,date(2,1)),+date(3,31,9));
  r.last=true;
  assert.equal(+upcoming(s,date(2,1)),+date(2,28,9));
});
test('empty schedule is distinct from a one-time start',()=>{
  const s={rule:rule(),minutes:540};
  assert.equal(upcoming(s,date(1,1)),null);
  s.rule.once=true;
  assert.equal(+upcoming(s,date(1,1,10)),+date(1,2,9));
});
