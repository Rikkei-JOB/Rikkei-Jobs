const {test}=require('node:test');
const assert=require('node:assert/strict');
const {spawn}=require('node:child_process');
const fs=require('node:fs/promises');
const path=require('node:path');
const os=require('node:os');
const net=require('node:net');
test('separate TT03 fixture survives reload without modifying baseline',async()=>{
 const folder=await fs.mkdtemp(path.join(os.tmpdir(),'tt03-mock-'));const file=path.join(folder,'data.json');
 const db=JSON.parse(await fs.readFile(path.join(__dirname,'../data.json'),'utf8'));
 db.internships['lms-sv-003']=[{batchId:'IOC-JB-2026-12',finalScore:null,tasks:[]}];await fs.writeFile(file,JSON.stringify(db));
 const reservation=net.createServer();await new Promise(resolve=>reservation.listen(0,'127.0.0.1',resolve));const port=reservation.address().port;await new Promise(resolve=>reservation.close(resolve));
 const server=spawn(process.execPath,[path.join(__dirname,'../server.js')],{env:{...process.env,PORT:String(port),MOCK_DATA_FILE:file},stdio:'ignore'});
 try{
  let ready=false;for(let i=0;i<100;i++){try{await fetch('http://127.0.0.1:'+port+'/mock/requests');ready=true;break;}catch{await new Promise(r=>setTimeout(r,30));}}
  assert.ok(ready,'mock starts');
  async function periods(){return (await fetch('http://127.0.0.1:'+port+'/pm/students/lms-sv-003/internships',{headers:{'X-Service-Key':'dev-key'}})).json();}
  assert.equal((await periods())[0]?.batchId,'IOC-JB-2026-12');await fetch('http://127.0.0.1:'+port+'/mock/reload',{method:'POST'});assert.equal((await periods()).length,1);
  assert.deepEqual(require('../data.json').internships['lms-sv-003'],[]);
 }finally{server.kill();await fs.rm(folder,{recursive:true,force:true});}
});

