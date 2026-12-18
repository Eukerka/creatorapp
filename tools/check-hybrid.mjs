import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {execFileSync} from 'node:child_process';
const directory=process.argv[2];
const saved = new Map();
async function run(version, page, expected, check) {
  const apk = `${directory}/hybrid-${version}.apk`;
  const asset = name => execFileSync('unzip',['-p',apk,`assets/offline/${name}`]);
  const index = new Map(asset('index.tsv').toString().trimEnd().split('\n').map(line => {
    const [url,,path] = line.split('\t'); return [url,path];
  }));
  const origin = 'https://example.net';
  const base = `${origin}/${page}/`;
  const read = ref => {
    const url = new URL(ref,base).href;
    assert(index.has(url), `Network disabled: ${url}`);
    return asset(index.get(url));
  };
  assert.match(read(base).toString(), /<button id='eq'>=/);
  assert.match(read(base).toString(), /<input id='retain' type='checkbox'>/);
  assert.equal(read('/image.png')[0],0x89);
  const c = {retain:{},eq:{},n:{value:'7'},answer:{},
    localStorage:{getItem:key=>saved.get(key),setItem:(key,val)=>saved.set(key,val)},
    fetch:async ref=>({json:async()=>JSON.parse(read(ref))})};
  vm.runInNewContext(read('/shared.js').toString(),c,{timeout:1000});
  assert.equal(c.retain.checked,check);
  await c.eq.onclick();
  assert.equal(c.answer.value,expected);
  c.retain.checked = true;
  c.retain.onchange();
}
await run(3,'alpha',14,false);
await run(3,'beta',21,true);
await run(4,'beta',28,true);
console.log('Hybrid fixture: offline JS returned 14/21/28 and simulated origin storage retained its toggle.');
