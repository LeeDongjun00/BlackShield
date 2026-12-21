((key,lang)=>{
  if (!document.body) return false;
  const original=new Map(), queued=new Set(), pending=new Map();
  const pattern=lang==='ja'?/[ぁ-ヿ一-鿿]/:/[a-zA-Z]/;
  const excluded='script,style,noscript,textarea,input,select,code,pre,svg,math,[translate=no],.notranslate,[hidden],[aria-hidden=true],[role=textbox]';
  let serial=0;
  function eligible(n){
    const p=n.parentElement;
    return p && n.isConnected && !p.isContentEditable && !p.closest(excluded);
  }
  function add(n){
    if(n.nodeType!==3 || !eligible(n))return;
    const old=original.get(n);
    if(old && old.after===n.data)return;
    original.delete(n);
    if(n.length<=4000 && pattern.test(n.data))queued.add(n);
  }
  function scan(root){
    if(root.nodeType===3)return add(root);
    const walk=document.createTreeWalker(root,NodeFilter.SHOW_TEXT);
    while(walk.nextNode())add(walk.currentNode);
  }
  const observer=new MutationObserver(records=>{
    for(const m of records){
      if(m.type==='characterData')add(m.target);
      else m.addedNodes.forEach(scan);
    }
    for(const n of original.keys())if(!n.isConnected)original.delete(n);
  });
  observer.observe(document.body,{subtree:true,characterData:true,childList:true});
  scan(document.body);
  window[key]={
    next(){
      const batch=[];
      for(const n of queued){
        queued.delete(n);
        if(!eligible(n)||n.length>4000||!pattern.test(n.data))continue;
        const id=++serial;
        pending.set(id,{node:n,before:n.data});
        batch.push([id,n.data.trim()]);
        if(batch.length===12)break;
      }
      return batch;
    },
    apply(items){
      for(const [id,text] of items){
        const item=pending.get(id);
        pending.delete(id);
        if(!item || !text)continue;
        const {node,before}=item;
        if(!eligible(node)||node.data!==before)continue;
        const after=before.replace(before.trim(),()=>text);
        original.set(node,{before,after});
        node.data=after;
      }
    },
    stop(){
      observer.disconnect();
      for(const [n,{before,after}] of original)if(n.data===after)n.data=before;
      delete window[key];
    }
  };
  return true;
})
