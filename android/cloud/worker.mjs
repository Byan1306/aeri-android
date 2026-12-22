// SPDX-License-Identifier: GPL-3.0-only
// Cloudflare Durable Object adapter for the same ciphertext-only sync API.
const MAX = 700 * 1024 + 32;
const ID = /^\/v1\/library\/([a-f0-9]{64})$/;
const AUTH = /^Bearer ([a-f0-9]{64})$/;
const encoder = new TextEncoder();
const hex = bytes => [...new Uint8Array(bytes)].map(x => x.toString(16).padStart(2,"0")).join("");
const digest = async value => hex(await crypto.subtle.digest("SHA-256",encoder.encode(value)));
const revision = () => hex(crypto.getRandomValues(new Uint8Array(16)));
function response(status,rev=null,body=null){
  const headers={"Cache-Control":"no-store","Content-Type":"application/octet-stream"};
  if(rev)headers.ETag='"'+rev+'"';
  return new Response(body,{status,headers});
}
function same(a,b){
  if(typeof a!=="string"||typeof b!=="string"||a.length!==b.length)return false;
  let diff=0;for(let i=0;i<a.length;i++)diff|=a.charCodeAt(i)^b.charCodeAt(i);
  return diff===0;
}
async function readBounded(request){
  const reader=request.body?.getReader();if(!reader)return null;
  const parts=[];let total=0;
  try{
    for(;;){const {done,value}=await reader.read();if(done)break;
      total+=value.byteLength;if(total>MAX){await reader.cancel();return null;}parts.push(value)}
  }finally{reader.releaseLock()}
  if(total<32)return null;
  const data=new Uint8Array(total);let pos=0;
  for(const value of parts){data.set(value,pos);pos+=value.byteLength}
  return new TextDecoder().decode(data.slice(0,4))==="AER1"?data.buffer:null;
}
export class CloudStore {
  constructor(ctx, env) {
    this.ctx=ctx;this.env=env;this.minute=-1;this.requests=0;this.groups=new Map();
  }
  allow(group){
    const minute=Math.floor(Date.now()/60000);
    if(minute!==this.minute){this.minute=minute;this.requests=0;this.groups.clear()}
    const count=this.groups.get(group)||0;
    if(this.requests>=600||count>=30)return false;
    this.requests++;this.groups.set(group,count+1);return true;
  }
  async fetch(request){
    const group=new URL(request.url).pathname.match(ID)?.[1];
    const token=request.headers.get("Authorization")?.match(AUTH)?.[1];
    if(!group)return response(404);
    if(!token)return response(401);
    if(!this.allow(group))return response(429);
    const auth=await digest(token);
    const match=request.headers.get("If-Match"), create=request.headers.get("If-None-Match");
    const key="g:"+group;
    let data=null;
    if(request.method==="PUT"){
      if(request.headers.get("Content-Type")?.split(";")[0].trim()!=="application/octet-stream")return response(400);
      data=await readBounded(request);if(!data)return response(400);
    }
    if(!["GET","PUT","DELETE"].includes(request.method))return response(405);
    return await this.ctx.storage.transaction(async txn=>{
      const row=await txn.get(key);
      if(row&&!same(row.auth,auth))return response(401);
      if(request.method==="GET")return row?response(200,row.rev,row.data):response(404);
      if(request.method==="DELETE"){
        if(!row)return response(404);
        if(match!=='"'+row.rev+'"')return response(412);
        await txn.delete(key);const count=await txn.get("count")||0;await txn.put("count",Math.max(0,count-1));
        return response(204);
      }
      if(!row){
        if(create!=="*"||match!==null)return response(412);
        const count=await txn.get("count")||0;
        const quota=Math.min(10000,Math.max(1,Number(this.env.MAX_GROUPS)||1000));
        if(count>=quota)return response(507);
        const rev=revision();await txn.put(key,{auth,rev,data});await txn.put("count",count+1);
        return response(201,rev);
      }
      if(create!==null||match!=='"'+row.rev+'"')return response(412);
      const rev=revision();await txn.put(key,{auth,rev,data});return response(200,rev);
    });
  }
}
export default {
  async fetch(request,env){
    const path=new URL(request.url).pathname;
    if(path==="/health"&&request.method==="GET")return new Response("ok",{headers:{"Cache-Control":"no-store"}});
    if(!ID.test(path))return response(404);
    if(!AUTH.test(request.headers.get("Authorization")||""))return response(401);
    // One bounded object for the beta; deployment must also configure edge abuse limits.
    return env.CLOUD_STORE.get(env.CLOUD_STORE.idFromName("aeri-cloud-v1")).fetch(request);
  }
};
