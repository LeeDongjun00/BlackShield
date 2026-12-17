(() => {
  document.dispatchEvent(new Event('blackshield-close-gallery'))
  const urls = new Map()
  const source = document.images
  const all=[]
  const limit = source.length
  const key = Symbol.for('blackshield.gallery.position')
  const previous = Number.isSafeInteger(document[key]) ? Math.max(0,document[key]) : 0
  let cursor=0
  function collect() {
    const end=Math.min(limit,cursor+240)
    while (cursor<end) {
      const img=source[cursor++]
      if (!img) continue
      if (/^http:/i.test(img.src)) continue
      if (img.closest('ins.adsbygoogle,.ad-banner,.advertisement,.ad-slot,[data-ad-slot]')) continue
      const lazy = [img.dataset.source, img.dataset.lazySrc, img.dataset.src, img.dataset.original]
      if (!lazy.some(Boolean) && img.naturalWidth && Math.max(img.naturalWidth, img.naturalHeight) < 64) continue
      for (const value of [...lazy, img.currentSrc, img.getAttribute('src')]) {
        if (!value || value.startsWith('#')) continue
        try {
          const url = new URL(value, document.baseURI)
          if (url.protocol !== 'https:' || url.username || url.password) continue
          if (lazy.includes(value) && url.origin !== location.origin && !/\.(pstatic\.net|naver\.net|naver\.com)$/.test(url.hostname) && url.href !== img.currentSrc) continue
          if (!urls.has(url.href)){
            const item={order:all.length,url:url.href,alt:img.alt.slice(0,100),size:Math.max(img.naturalWidth,img.naturalHeight)}
            all.push(item)
            urls.set(url.href,item)
          }
          break
        } catch {}
      }
    }

  }
  collect()
  if (!urls.size && cursor>=limit) return 'empty'
  const host = document.createElement('div')
  const root = host.attachShadow({mode:'closed'})
  const make = (tag, parent, text) => {
    const el = document.createElement(tag)
    if (text) el.textContent = text
    parent.append(el)
    return el
  }
  const dialog = make('dialog', root)
  dialog.setAttribute('aria-label','이미지 모아보기')
  make('style',root,`
    dialog{border:1px solid #43515f;border-radius:22px;box-sizing:border-box;background:#141b23;color:#f1f6fb;width:min(96vw,1080px);max-width:96vw;height:90vh;max-height:94vh;padding:0;font:16px system-ui}
    dialog[open]{display:flex;flex-direction:column}
    dialog::backdrop{background:#040810ca}
    header,footer{display:flex;align-items:center;gap:10px;padding:10px 14px}
    header b{flex:1}button{border:none;border-radius:14px;color:#c2e6ff;background:#263647;min-height:46px;padding:0 14px;font:inherit;cursor:pointer}
    section{flex:1;overflow:auto;overscroll-behavior:contain;display:grid;grid-template-columns:repeat(auto-fill,minmax(min(125px,40%),1fr));gap:8px;align-content:start;padding:0 12px 12px}
    section button{padding:0;aspect-ratio:1;overflow:hidden}
    img{width:100%;height:100%;object-fit:cover;display:block}
    main{flex:1;min-height:0;display:flex;flex-direction:column}main img{object-fit:contain;min-height:0;flex:1}
    footer{justify-content:center}[hidden]{display:none!important}
    nav{display:flex;gap:6px;padding:0 10px 8px;flex-wrap:wrap;align-items:center}
    nav button,select{font:14px system-ui;color:#d6edff;background:#253242;border:none;border-radius:10px;padding:0 9px;min-height:40px}
    section.flow{display:block}section.flow button{aspect-ratio:auto;width:100%;margin:0 0 4px;display:block}section.flow img{height:auto;object-fit:contain}
    dialog.wide{width:100vw;max-width:100vw;height:100dvh;max-height:100vh;border:0;border-radius:0}
    aside{text-align:center;color:#b6cad9;font-size:13px;padding:4px}
    footer button{padding:0 10px}button:disabled{opacity:.4}
    @media(max-height:480px){header,footer{padding:3px 8px}header button,footer button{min-height:36px}}
  `)
  const header = make('header',dialog)

  const title=make('b',header)
  const expand=make('button',header,'전체')
  expand.onclick=()=>{expand.textContent=dialog.classList.toggle('wide')?'축소':'전체'}
  const close=make('button',header,'닫기')
  const nav=make('nav',dialog)
  const flow=make('button',nav,'세로 보기')
  const select=make('select',nav)
  select.setAttribute('aria-label','이미지 긴 변 기준')
  for(const size of [0,500,1000,2000]) make('option',select,size?size+'px 이상':'모든 크기').value=size
  const prev=make('button',nav,'이전 묶음')
  const next=make('button',nav,'다음 묶음')
  const grid=make('section',dialog)
  const full=make('main',dialog)
  full.hidden=true
  const large=make('img',full)
  large.referrerPolicy='no-referrer'
  const caption=make('aside',full)
  const footer=make('footer',full)
  let entries=[],seen=0,page=0,index=0,timer,observer
  let active=true,interacted=false
  const batch=160
  const remember=i=>{
    if(!entries[i])return
    document[key]=entries[i].order
    interacted=true
  }
  const update=()=>{
    title.textContent=full.hidden?(entries.length?'이미지 '+entries.length+'장':'이미지 없음'):(index+1)+' / '+entries.length
    prev.disabled=!page
    next.disabled=(page+1)*batch>=entries.length
    prev.hidden=next.hidden=entries.length<=batch
  }
  function show(i){
    if(!entries.length)return
    index=(i+entries.length)%entries.length
    remember(index)
    grid.hidden=nav.hidden=true
    full.hidden=false
    large.alt=entries[index].alt || '이미지 '+(index+1)
    caption.textContent='불러오는 중'
    large.onload=()=>{caption.textContent=large.naturalWidth+' × '+large.naturalHeight+' · 길게 눌러 격리'}
    large.onerror=()=>{caption.textContent='이미지 로드 실패'}
    large.src=entries[index].url
    update()
  }
  function draw(position=0){
    if(observer)observer.disconnect()
    grid.replaceChildren()
    if(grid.classList.contains('flow') && window.IntersectionObserver){
      observer=new IntersectionObserver(rows=>{
        if(!active || grid.hidden)return
        const row=rows.find(r=>r.isIntersecting)
        if(row)remember(Number(row.target.dataset.idx))
      },{root:grid})
    }else observer=null
    const start=page*batch
    for(let i=start;i<Math.min(entries.length,start+batch);i++){
      const entry=entries[i]
      const tile=make('button',grid)
      tile.dataset.idx=i
      const image=make('img',tile)
      image.loading='lazy'
      image.referrerPolicy='no-referrer'
      image.alt=entry.alt||'이미지 '+(i+1)
      image.onload=()=>{entry.size=Math.max(image.naturalWidth,image.naturalHeight)}
      image.onerror=()=>{tile.textContent='불러오기 실패'}
      image.src=entry.url
      tile.onclick=()=>show(i)
      if(observer)observer.observe(tile)
    }
    if(!entries.length)make('p',grid,cursor<limit?'이미지 찾는 중':'조건에 맞는 이미지가 없습니다.')
    grid.scrollTop=0
    const anchor=grid.querySelector('[data-idx="'+position+'"]')
    if(anchor&&position>start)anchor.scrollIntoView({block:'center'})
    update()
  }
  function load(){
    const old=entries.length
    const min=Number(select.value)
    while(seen<all.length){
      const item=all[seen++]
      if(item.size>=min)entries.push(item)
    }
    const target=interacted?0:Math.min(previous,Math.max(0,entries.length-1))
    if(!interacted)page=Math.floor(target/batch)
    if(!seen||(!old&&cursor>=limit)||(entries.length>old&&(old<(page+1)*batch||target>=old)))draw(target)
    else update()
    if(cursor<limit)timer=setTimeout(()=>{if(active){collect();load()}},16)
  }
  prev.onclick=()=>{page--;remember(page*batch);draw()}
  next.onclick=()=>{page++;remember(page*batch);draw()}
  flow.onclick=()=>{interacted=true;flow.textContent=grid.classList.toggle('flow')?'격자 보기':'세로 보기';draw()}
  select.onchange=()=>{
    interacted=true;page=0;entries=all.filter(entry=>entry.size>=Number(select.value));draw()
  }
  make('button',footer,'이전').onclick=()=>show(index-1)
  const list=()=>{
    full.hidden=true;grid.hidden=nav.hidden=false;page=Math.floor(index/batch);draw(index)
  }
  make('button',footer,'목록').onclick=list
  make('button',footer,'다음').onclick=()=>show(index+1)
  const dismiss=()=>dialog.close()
  const back=event=>{
    event.preventDefault()
    if (full.hidden) dismiss()
    else list()
  }
  document.addEventListener('blackshield-close-gallery',dismiss)
  document.addEventListener('blackshield-back',back)
  const cleanup=()=>{
    active=false
    clearTimeout(timer)
    if(observer)observer.disconnect()
    host.remove()
    document.removeEventListener('blackshield-close-gallery',dismiss)
    document.removeEventListener('blackshield-back',back)
    window.removeEventListener('pagehide',cleanup)
  }
  dialog.onclose=cleanup
  close.onclick=()=>dialog.close()
  window.addEventListener('pagehide',cleanup)
  document.documentElement.append(host)
  try { dialog.showModal() } catch {cleanup();return 'error'}
  load()
  return 'shown'
})()
