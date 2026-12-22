// The only inputs are text strings. No HTML or external resources are loaded.
'use strict';
const Drift = (() => {
  let engine, service, models = [], state = 0;
  const cfg = Object.entries({
    'beam-size':1, normalize:1, 'word-penalty':0, 'max-length-break':96,
    'mini-batch-words':256, workspace:48, 'max-length-factor':2.3, 'skip-cost':true,
    'cpu-threads':0, quiet:true, 'quiet-translation':true,
    'gemm-precision':'int8shiftAlphaAll', alignment:'soft'
  }).map(([k,v]) => `            ${k}: ${v}\n`).join('');
  async function local(path) {
    const r = await fetch(path);
    if (!r.ok) throw new Error('Missing model: ' + path);
    return new Uint8Array(await r.arrayBuffer());
  }
  async function model(pair) {
    if (!['jaen','koen','enzh','enes','enfr'].includes(pair)) throw new Error('Unsupported pair');
    const blob = async kind => {
      const data = await local('mt/' + pair + '-' + kind);
      const mem = new engine.AlignedMemory(data.length, kind === 'model' ? 256 : 64);
      mem.getByteArrayView().set(data);
      return mem;
    };
    const weights = await blob('model'), lex = await blob('lex');
    const vocab = new engine.AlignedMemoryList();
    for (const k of pair === 'enzh' ? ['srcvocab','trgvocab'] : ['vocab']) vocab.push_back(await blob(k));
    return new engine.TranslationModel(pair.slice(0,2), pair === 'enzh' ? 'zh-Hans' : pair.slice(2),
      '\n' + cfg, weights, lex, vocab, null);
  }
  async function init(source, target) {
    try {
      const wasmBinary = await local('bergamot.wasm');
      engine = await new Promise((resolve,reject) => {
        const api = loadBergamot({wasmBinary, INITIAL_MEMORY:41943040, print:()=>{}, printErr:()=>{},
          onAbort:() => { state = -1; reject(new Error('WASM')); },
          onRuntimeInitialized:() => Promise.resolve().then(() => resolve(api))});
      });
      if (source !== 'en') models.push(await model(source + 'en'));
      if (target !== 'en') models.push(await model('en' + target));
      service = new engine.BlockingService({cacheSize:0});
      // Pay the lazy WASM compilation cost once, before the ball turns green.
      run([{ja:'こんにちは。', ko:'안녕하세요.', en:'Hello.'}[source]]);
      state = 1;
    } catch(e) { state = -1; if (typeof window === 'undefined') throw e; }
  }
  function run(lines) {
    const input = new engine.VectorString(), options = new engine.VectorResponseOptions();
    let output;
    try {
      for (const text of lines) {
        input.push_back(text);
        options.push_back({qualityScores:false, alignment:true, html:false});
      }
      output = models.length === 1 ? service.translate(models[0],input,options)
        : service.translateViaPivoting(models[0],models[1],input,options);
      const result = [];
      for (let i=0; i<output.size(); i++) {
        const r = output.get(i);
        result.push(r.getTranslatedText().trim());
        if (r.delete) r.delete();
      }
      return result;
    } finally { if (output) output.delete(); input.delete(); options.delete(); }
  }
  return {init,run,status:() => state};
})();
