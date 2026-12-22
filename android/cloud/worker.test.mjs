// SPDX-License-Identifier: GPL-3.0-only
import test from "node:test";
import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";
import { CloudStore } from "./worker.mjs";
if(!globalThis.crypto)globalThis.crypto=webcrypto;
test("encrypted cloud protocol auth, CAS, delete and quota",async()=>{
 const map=new Map();
 const storage={transaction:async f=>f({get:async k=>map.get(k),put:async(k,v)=>map.set(k,v),delete:async k=>map.delete(k)})};
 const store=new CloudStore({storage},{MAX_GROUPS:"1"});
 const addr="https://sync.example/v1/library/"+"a".repeat(64);
 const token="Bearer "+"b".repeat(64);
 const data=new Uint8Array(32);data.set(new TextEncoder().encode("AER1"));
 async function req(method,headers={},body=null,url=addr){
   return store.fetch(new Request(url,{method,headers:{Authorization:token,...headers},body}));
 }
 assert.equal((await req("GET")).status,404);
 const put=await req("PUT",{"If-None-Match":"*","Content-Type":"application/octet-stream"},data);
 assert.equal(put.status,201);const rev=put.headers.get("ETag");
 assert.equal((await req("GET",{Authorization:"Bearer "+"c".repeat(64)})).status,401);
 assert.equal((await req("PUT",{"If-None-Match":"*","Content-Type":"application/octet-stream"},data)).status,412);
 assert.equal((await req("PUT",{"If-None-Match":"*","Content-Type":"application/octet-stream"},data,"https://sync.example/v1/library/"+"d".repeat(64))).status,507);
 const get=await req("GET");assert.equal(get.headers.get("ETag"),rev);assert.deepEqual(new Uint8Array(await get.arrayBuffer()),data);
 assert.equal((await req("DELETE",{"If-Match":rev})).status,204);
 assert.equal((await req("GET")).status,404);
});
