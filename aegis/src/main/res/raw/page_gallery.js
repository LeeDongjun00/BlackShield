(() => {
  const urls = new Map()
  document.dispatchEvent(new Event('blackshield-close-gallery'))
  for (const img of document.images) {
    if (urls.size >= 160) break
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
        if (!urls.has(url.href)) urls.set(url.href, img.alt.slice(0,100))
        break
      } catch {}
    }
  }
  if (!urls.size) return 'empty'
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
  `)
  const header = make('header',dialog)
  const title = make('b',header,'이미지 · '+urls.size+'장')
  const close = make('button',header,'닫기')
  const grid = make('section',dialog)
  const full = make('main',dialog)
  full.hidden = true
  const large = make('img',full)
  large.referrerPolicy='no-referrer'
  const footer = make('footer',full)
  const entries = Array.from(urls)
  let index = 0
  function show(i) {
    index = (i + entries.length) % entries.length
    grid.hidden = true
    full.hidden = false
    title.textContent = (index+1)+' / '+entries.length
    large.alt = entries[index][1] || '이미지 '+(index+1)
    large.src = entries[index][0]
  }
  make('button',footer,'이전').onclick=()=>show(index-1)
  const list=()=>{
    full.hidden=true
    grid.hidden=false
    title.textContent='이미지 · '+entries.length+'장'
  }
  make('button',footer,'목록').onclick=list
  make('button',footer,'다음').onclick=()=>show(index+1)
  entries.forEach(([url,alt],i)=>{
    const tile=make('button',grid)
    const image=make('img',tile)
    image.loading='lazy'
    image.referrerPolicy='no-referrer'
    image.alt=alt || '이미지 '+(i+1)
    image.onerror=()=>{ tile.textContent='불러오기 실패' }
    image.src=url
    tile.onclick=()=>show(i)
  })
  const dismiss=()=>dialog.close()
  const back=event=>{
    event.preventDefault()
    if (full.hidden) dismiss()
    else list()
  }
  document.addEventListener('blackshield-close-gallery',dismiss)
  document.addEventListener('blackshield-back',back)
  const cleanup=()=>{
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
  return 'shown'
})()
