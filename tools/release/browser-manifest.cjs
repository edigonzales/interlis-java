'use strict';
const fs=require('node:fs'),path=require('node:path');const {createHash}=require('node:crypto');
const root=fs.realpathSync(path.resolve(__dirname,'../..'));
const hash=value=>createHash('sha256').update(value).digest('hex');
(async()=>{
 const web=path.resolve(process.argv[2]||path.join(root,'interlis-wasm-teavm/build/web'));if(!web.startsWith(root+path.sep))throw Error('browser output outside project');
 const compiler=path.join(web,'interlis-compiler.wasm'),runtime=path.join(web,'interlis-compiler.wasm-runtime.js');
 const artifacts=Object.fromEntries([compiler,runtime].map(file=>[path.relative(root,file).split(path.sep).join('/'),hash(fs.readFileSync(file))]));
 require(runtime);const api=(await TeaVM.wasmGC.load(compiler)).exports;
 const protocol = 'interlis.compiler', protocolVersion = '3.1';
 const request = (operation, sessionId) => JSON.parse(api.handle(JSON.stringify({
   protocol, protocolVersion, requestId: operation, operation, sessionId, params: {}
 })));
 const opened = request('openSession');
 if (opened.status !== 'ok' || opened.protocol !== protocol || opened.protocolVersion !== protocolVersion) {
   throw Error('cannot open a session with the packaged Wasm compiler');
 }
 if (request('closeSession', opened.result.sessionId).result?.closed !== true) {
   throw Error('cannot close the packaged Wasm compiler session');
 }
 const walk=directory=>fs.readdirSync(directory,{withFileTypes:true}).flatMap(e=>e.isDirectory()?walk(path.join(directory,e.name)):[path.join(directory,e.name)]);
 const resources={};for(const file of walk(web).sort()){const name=path.relative(web,file).split(path.sep).join('/');if(name==='build-manifest.json')continue;const bytes=fs.readFileSync(file);resources[name]={sha256:hash(bytes),bytes:bytes.length};}
 const versionPath=process.argv[3];
 if(!versionPath||!path.isAbsolute(versionPath))throw Error('explicit CLI version manifest required');
 const versionBytes=fs.readFileSync(versionPath);
 const versions=JSON.parse(versionBytes);
 if (versions.version !== opened.result.toolVersion || versions.protocol !== opened.protocol + '/' + opened.protocolVersion) {
   throw Error('actual CLI/compiler versions disagree');
 }
 for(const [file,sha256] of Object.entries(artifacts))if(hash(fs.readFileSync(path.join(root,file)))!==sha256)throw Error('browser artifact changed during preparation');
 const result={schemaVersion:'4.0',versions,gitCommit:versions.gitCommit,artifacts,resources};
 fs.writeFileSync(path.join(web,'build-manifest.json'),JSON.stringify(result,null,2)+'\n');console.log('BROWSER_BUILD_MANIFEST_PASS',Object.keys(resources).length,versions.gitCommit);
})().catch(error=>{console.error(error);process.exitCode=1;});
