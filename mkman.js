const fs=require('fs');
const {parse,build}=require('/workspace/项目/unicom_api/mod/axml.js');
const src=fs.readFileSync(process.argv[2]);
const m=parse(src);
const S=s=>{let i=m.strings.indexOf(s); if(i>=0)return i; m.strings.push(s); return m.strings.length-1;};
const nsUri=S('http://schemas.android.com/apk/res/android');
const nameStr=S('name');
const permTag=S('uses-permission');
function mkPerm(p){return [
  {t:0x0102,name:permTag,ns:0xffffffff,attrs:[{ns:nsUri,name:nameStr,raw:S(p),type:0x03,data:S(p)}]},
  {t:0x0103,name:permTag}
];}
let insertAt=-1;
for(let i=0;i<m.nodes.length;i++){const e=m.nodes[i]; if(e.t===0x0103&&m.strings[e.name]==='uses-sdk'){insertAt=i+1;break;}}
if(insertAt<0){console.error('uses-sdk END not found');process.exit(1);}
const perms=['android.permission.INTERNET','android.permission.ACCESS_NETWORK_STATE'];
const add=[];for(const p of perms)add.push(...mkPerm(p));
m.nodes.splice(insertAt,0,...add);
(function(){
  const valTrue=S("true");
  const attrClear=S("usesCleartextTraffic");
  const app=m.nodes.find(n=>n.t===0x0102 && m.strings[n.name]==="application");
  if(app){
    if(!app.attrs.some(a=>m.strings[a.name]==="usesCleartextTraffic")){
      app.attrs.push({ns:nsUri,name:attrClear,raw:valTrue,type:0x12,data:1});
      while(m.resmap.length<=attrClear) m.resmap.push(0);
      m.resmap[attrClear]=0x010104ec;
    }
    const labelIdx=S("通知栏话费插件");
    const la=app.attrs.find(a=>m.strings[a.name]==="label");
    if(la){ la.type=0x03; la.data=labelIdx; la.raw=labelIdx; }
    else { app.attrs.push({ns:nsUri,name:S("label"),raw:labelIdx,type:0x03,data:labelIdx}); }
  }
})();
fs.writeFileSync(process.argv[3],build(m));
console.log('nodes',m.nodes.length,'out bytes',fs.statSync(process.argv[3]).size);
