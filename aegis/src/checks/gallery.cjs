const {chromium}=require('playwright-core')
const js=require('fs').readFileSync(require('node:path').join(__dirname,'../main/res/raw/page_gallery.js'),'utf8')
const assert=require('node:assert/strict')
;(async()=>{
 const b=await chromium.launch({channel:'chrome',headless:true})
 try{
 for(const width of [360,1000]){
 const p=await b.newPage({viewport:{width,height:740}})
 await p.route('**/*',r=>r.fulfill({status:200,contentType:'text/html',body:'<!doctype html><body></body>'}))
 await p.goto('https://example.test/')
 await p.evaluate(()=>{const attach=Element.prototype.attachShadow;Element.prototype.attachShadow=function(o){window.root=attach.call(this,o);return window.root}})
 await p.evaluate(()=>{document.body.innerHTML=Array.from({length:1000},(_,i)=>'<img data-src="/img'+i+'.jpg">').join('')
 for(const [i,img] of Array.from(document.images).entries())Object.defineProperty(img,'naturalWidth',{value:i%2===0?800:2100})})
 assert.equal(await p.evaluate(js),'shown')
 await p.waitForFunction(()=>root.querySelector('b').textContent.includes('1000'),null,{timeout:5000})
 const result=await p.evaluate(()=>{
 const nav=root.querySelector('nav'),grid=root.querySelector('section')
 const size=grid.children.length
 nav.lastChild.click()
 const second=grid.firstChild.dataset.idx
 nav.firstChild.click()
 const flow=grid.classList.contains('flow')
 root.querySelector('header button').click()
 const wide=root.querySelector('dialog').classList.contains('wide')
 const filter=nav.querySelector('select')
 filter.value='2000';filter.onchange()
 const title=root.querySelector('b').textContent
 filter.value='0';filter.onchange()
 nav.lastChild.click()
 grid.children[12].click()
 root.querySelector('header button:last-child').click()
 return [size,second,flow,wide,title]
 })
 assert.deepEqual(result,[160,'160',true,true,'이미지 500장'])
 await p.evaluate(js)
 assert.equal(await p.evaluate(()=>root.querySelector('section button').dataset.idx),'160')
 console.log(width,'pagination/filter/flow/resume PASS')
 await p.close()
 }
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
