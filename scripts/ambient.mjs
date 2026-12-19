// Bake soft contact shadows by sampling visibility from a Fibonacci hemisphere.
// Only the scalar visibility is stored, so diffuse lighting still responds to camera motion.
export function visibility(v, idx) {
    const n=v.length/8, r=400, depth=new Float32Array(r*r);
    const coords=new Float32Array(n*3), sum=new Float32Array(n), hit=new Float32Array(n);
    for(let j=0;j<64;j++){
        const angle=j*2.3999632, y=(j+.5)/64, h=Math.sqrt(1-y*y);
        const s=Math.sin(angle), c=Math.cos(angle);
        depth.fill(-10);
        for(let i=0;i<n;i++) {
            const x=v[i*8], a=v[i*8+1], z=v[i*8+2], q=x*s+z*c;
            coords[3*i]=(x*c-z*s)*160+r/2;
            coords[3*i+1]=(a*h-q*y)*160+r/2;
            coords[3*i+2]=a*y+q*h;
        }
        for(let k=0;k<idx.length;k+=3){
            const a=3*idx[k],b=3*idx[k+1],d=3*idx[k+2];
            const ax=coords[a],ay=coords[a+1], bx=coords[b],by=coords[b+1], cx=coords[d],cy=coords[d+1];
            const l=Math.max(0,Math.ceil(Math.min(ax,bx,cx))), u=Math.min(r-1,Math.max(ax,bx,cx));
            const top=Math.max(0,Math.ceil(Math.min(ay,by,cy))), bot=Math.min(r-1,Math.max(ay,by,cy));
            const det=(bx-ax)*(cy-ay)-(by-ay)*(cx-ax);
            if(Math.abs(det)<1e-6)continue;
            for(let py=top;py<=bot;py++)for(let px=l;px<=u;px++){
                const B=((px-ax)*(cy-ay)-(py-ay)*(cx-ax))/det;
                const C=((py-ay)*(bx-ax)-(px-ax)*(by-ay))/det;
                if(B<0||C<0||B+C>1)continue;
                const z=coords[a+2]*(1-B-C)+coords[b+2]*B+coords[d+2]*C;
                const p=py*r+px;
                if(z>depth[p])depth[p]=z;
            }
        }
        for(let i=0;i<n;i++) {
            const w=Math.max(0,v[8*i+3]*s*h+v[8*i+4]*y+v[8*i+5]*c*h);
            const p=Math.round(coords[3*i+1])*r+Math.round(coords[3*i]);
            const diff=depth[p]-coords[3*i+2];
            sum[i]+=w;
            if(diff>.015)hit[i]+=w/(1+diff*1.35);
        }
    }
    return hit.map((v,i)=>1-Math.min(1,v/Math.max(2,sum[i])));
}
