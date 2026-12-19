// Optional soft self-shadow layer for the mobile shader, written to _RIG.z.
// node scripts/light-friends.mjs after running sculpt_friends.py
import { readFileSync, writeFileSync } from 'node:fs';
import { visibility } from './ambient.mjs';

for(const name of ['mango','lumi','puff']) {
    const path='app/src/main/assets/friends/'+name+'.glb';
    const glb=readFileSync(path);
    const jsonEnd=20+glb.readUInt32LE(12);
    const doc=JSON.parse(glb.toString('utf8',20,jsonEnd));
    const start=jsonEnd+8, stride=doc.bufferViews[0].byteStride;
    const n=doc.bufferViews[0].byteLength/stride;
    const verts=new Float32Array(n*8),indices=[];
    const offsets=doc.nodes.map(j=>j.translation.slice());
    for(const [j,part] of doc.nodes.entries()){
        for(const child of part.children??[]){
            for(let i=0;i<3;i++)offsets[child][i]+=offsets[j][i];
        }
        if(part.mesh===undefined) continue;
        const p=doc.meshes[part.mesh].primitives[0],pos=doc.accessors[p.attributes.POSITION];
        const base=pos.byteOffset/stride;
        for(let i=base;i<base+pos.count;i++){
            for(let k=0;k<6;k++){
                verts[i*8+k]=(glb.readFloatLE(start+i*stride+4*k)+(offsets[j][k]??0))*.52;
            }
        }
        const ix=doc.accessors[p.indices];
        const at=start+doc.bufferViews[ix.bufferView].byteOffset+ix.byteOffset;
        for(let i=0;i<ix.count;i++) indices.push(base+glb.readUInt16LE(at+i*2));
    }
    const ao=visibility(verts,indices);
    for(let i=0;i<n;i++)glb[start+i*stride+38]=Math.round(255*ao[i]);
    writeFileSync(path,glb);
}
