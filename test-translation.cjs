const fs = require('fs'), vm = require('vm');
process.chdir(__dirname + '/app/src/main/assets');
global.fetch=async path=>({ok:true,arrayBuffer:async()=>fs.readFileSync(path)});
for(const f of ['bergamot.js','translate.js']) vm.runInThisContext(fs.readFileSync(f,'utf-8'));
const [src,dst]=process.argv.slice(2);
(async()=>{
  await Drift.init(src,dst);
  const text = {ja:['おはようございます！','今日はいい天気ですね。','待って！どこへ行くの？'],ko:['안녕하세요!','오늘 날씨가 좋아요.','어디 가세요?'],en:['Hello, world!','Where are you going?','Wait for me!']}[src];
  for(let i=0;i<3;i++) {
    const start=Date.now(); const out=Drift.run(text); if(out.length!==3||!out.every(s=>s.length>0))throw Error('inference');
    console.log(src,dst,Date.now()-start, out);
  }
})().catch(e=>{console.error(e);process.exitCode=1});
