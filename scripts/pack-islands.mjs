// Offline only. Install meshoptimizer@1.3.0 beside this file and put cwebp on PATH.
// node scripts/pack-islands.mjs beach.glb cave.glb beacon.glb [output directory]
// For actors pass Mango, Lumi, Puff, Boba, Mochi, Tobi egg GLBs, then Boba, Mochi, Tobi, then the output directory.
// Source sequence for the user models: 8 7 10 6 9 14 11 12 13.
import { visibility } from './ambient.mjs';
import { tmpdir } from 'node:os';
import { mkdtempSync, rmSync, readFileSync, mkdirSync, writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { join } from 'node:path';
import { MeshoptSimplifier, MeshoptEncoder } from 'meshoptimizer';

const files = process.argv.slice(2);
const actors=files.length===10;
if (!actors && files.length < 3) throw Error('Expected the three original GLBs in route order');
const out = files[actors?9:3] ?? 'app/src/main/assets/islands';
mkdirSync(out, {recursive:true});
await Promise.all([MeshoptSimplifier.ready, MeshoptEncoder.ready]);

for(const [isle,name] of (actors ? ['egg0','egg1','egg2','egg3','egg4','egg5','wild0','wild1','wild2'] : ['beach','cave','beacon']).entries()){
    const glb=readFileSync(files[isle]);
    const end=20+glb.readUInt32LE(12);
    const doc=JSON.parse(glb.toString('utf8',20,end));
    if(doc.nodes.length!==1 || doc.nodes[0].mesh!==0 || doc.nodes[0].matrix || doc.nodes[0].rotation ||
        doc.nodes[0].translation || doc.nodes[0].scale || doc.meshes[0].primitives.length!==1)
        throw Error('Export a single mesh with transforms applied');
    const p=doc.meshes[0].primitives[0], attr=p.attributes;
    function data(i) {
        const b=doc.bufferViews[i], pos=end+8+(b.byteOffset??0);
        if(b.byteStride)throw Error('Expected packed glTF buffers');
        return glb.subarray(pos,pos+b.byteLength);
    }
    function array(i,type){
        const a=doc.accessors[i], buf=data(a.bufferView);
        if(a.componentType!==type || a.byteOffset)throw Error('Unsupported accessor');
        return new (type===5126?Float32Array:Uint32Array)(buf.buffer,buf.byteOffset,buf.length/4);
    }
    const pos=array(attr.POSITION,5126), normal=array(attr.NORMAL,5126), uv=array(attr.TEXCOORD_0,5126);
    const indices=array(p.indices,5125), a=new Float32Array(pos.length/3*5);
    for(let i=0;i<pos.length/3;i++){
        a.set(uv.subarray(i*2,i*2+2),i*5);
        a.set(normal.subarray(i*3,i*3+3),i*5+2);
    }
    const [idx,err]=MeshoptSimplifier.simplifyWithAttributes(indices,pos,3,a,5,
        [.44,.44,.012,.012,.012],null,(actors ? (isle<6 ? 6800 : 14700) : 22000)*3,.035,['Prune']);
    const [remap,count]=MeshoptEncoder.reorderMesh(idx,true,false);
    if(count>65535)throw Error('Model exceeds 16-bit vertex budget');
    const vertices=new Float32Array(count*8);
    for(let i=0;i<remap.length;i++){
        const j=remap[i]; if(j===0xffffffff)continue;
        vertices.set(pos.subarray(i*3,i*3+3),j*8);
        vertices.set(normal.subarray(i*3,i*3+3),j*8+3);
        vertices.set(uv.subarray(i*2,i*2+2),j*8+6);
    }
    const light=visibility(vertices,idx);
    const ground=actors?0:[-.42624,-.33012,-.42763][isle];
    const bin=Buffer.alloc(12+count*16+idx.length*2);
    bin.write('ISL1');bin.writeUInt32LE(count,4);bin.writeUInt32LE(idx.length,8);
    for(let i=0;i<count;i++){
        const b=12+16*i;
        for(let j=0;j<3;j++){
            bin.writeInt16LE(Math.round((vertices[i*8+j]-(j===1?ground:0))*24000),b+j*2);
            bin.writeInt8(Math.round(vertices[i*8+j+3]*127),b+8+j);
        }
        bin.writeUInt16LE(Math.round(light[i]*65535),b+6);
        for(let j=0;j<2;j++)bin.writeUInt16LE(Math.round(vertices[i*8+6+j]*65535),b+12+j*2);
    }
    new Uint16Array(bin.buffer,bin.byteOffset+12+16*count,idx.length).set(idx);
    writeFileSync(join(out,name+'.mesh'),bin);
    const texture=doc.materials[p.material].pbrMetallicRoughness.baseColorTexture.index;
    const img=data(doc.images[doc.textures[texture].source].bufferView);
    const temp=mkdtempSync(join(tmpdir(),'island-'));
    try {
        const png=join(temp,'source.png');
        writeFileSync(png,img);
        execFileSync('cwebp',['-quiet','-q',actors?'91':'94','-resize',actors?'512':'1024',actors?'512':'1024',png,'-o',join(out,name+'.webp')]);
    } finally { rmSync(temp,{recursive:true}); }
    console.log(name,indices.length/3,'->',idx.length/3,'triangles,',count,'vertices, error',err);
}
