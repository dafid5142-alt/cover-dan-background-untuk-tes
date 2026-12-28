/* Penggambar filter wajah (WebGL). Bidang muka: jarak antar mata = 1, x kanan, y bawah, (0,0) di antara mata.
   Urutan tiap frame: video -> dua versi kabur -> latar -> jala muka (bentuk + kulit + riasan + jenggot) -> rambut. */
'use strict';
(function (G) {
  const M = G.Muka, { zMuka, proyeksi, jepit, halus } = M;

  /* ---------- daftar filter ----------
     bentuk: ['g',cx,cy,sx,sy,dx,dy] menggeser, ['s',cx,cy,sx,sy,kx,ky] memperbesar; berlaku simetris kiri-kanan bila cx>0 */
  const TUA = [['s', .5, .03, .21, .13, .96, .80], ['g', .60, -.33, .26, .13, .015, .055], ['g', .62, 1.02, .26, .30, .025, .085], ['g', .70, 1.46, .22, .20, .045, .05], ['s', 0, .66, .22, .24, 1.13, 1.08], ['s', 0, 1.12, .40, .13, .97, .82], ['g', .44, 1.16, .12, .12, .01, .035], ['g', 1.0, -.38, .20, .30, -.03, 0]];
  const FILTER = {
    tua: { bentuk: TUA, tua: 1, uban: 1 },
    kakek: { bentuk: TUA.concat([['s', 0, .66, .26, .26, 1.06, 1.05]]), tua: 1.08, uban: 1.1, jenggot: 1, warnaJenggot: [.80, .79, .77], jenis: 1 },
    nenek: { bentuk: TUA.concat([['g', .86, 1.25, .32, .42, -.07, -.02], ['s', 0, .62, .20, .30, .90, .97], ['s', .5, 0, .20, .13, 1.05, 1.10]]), tua: .92, uban: 1, dahi: 1, rambut: 1, jenisRambut: 1, warnaRambut: [.86, .85, .84], gincu: .55, warnaGincu: [.62, .24, .25], perona: .35, cukur: .7 },
    wanita: { bentuk: [['g', .86, 1.20, .34, .46, -.090, -.010], ['g', .34, 1.80, .24, .20, -.018, -.045], ['g', .74, .48, .24, .22, .022, -.02], ['s', 0, .60, .20, .34, .83, .96], ['s', .5, 0, .23, .16, 1.11, 1.20], ['g', .76, -.02, .12, .10, .01, -.03], ['s', .52, -.36, .34, .10, 1, .62], ['g', .56, -.38, .30, .14, 0, -.045], ['s', 0, 1.16, .40, .17, 1.02, 1.20]],
      mulus: 1, cukur: 1, cerah: .06, gincu: .78, warnaGincu: [.60, .155, .185], perona: .55, bayangMata: .6, celak: .85, alis: .8, dahi: 1, rambut: 1, jenisRambut: 0, warnaRambut: [.235, .140, .098] },
    pria: { bentuk: [['g', .82, 1.30, .28, .34, .075, .015], ['s', 0, 1.72, .30, .22, 1.10, 1.06], ['g', .52, -.34, .30, .12, 0, .035], ['s', 0, .64, .20, .28, 1.08, 1.03], ['s', 0, 1.14, .38, .15, 1.0, .90], ['s', .5, 0, .21, .13, .97, .92]],
      detail: .45, jenggot: 1, warnaJenggot: [.115, .082, .066], jenis: 0, alisTebal: 1 },
    anak: { bentuk: [['s', .5, .02, .25, .19, 1.32, 1.34], ['s', 0, .62, .22, .30, .66, .76], ['g', 0, .66, .26, .24, 0, -.06], ['s', 0, 1.12, .40, .20, .80, .90], ['g', 0, 1.12, .40, .20, 0, -.07], ['g', 0, 1.82, .60, .36, 0, -.27], ['g', .72, .92, .26, .30, .075, .0], ['g', .85, 1.45, .28, .28, -.02, -.12], ['g', 0, -.95, .80, .34, 0, -.10], ['s', .52, -.36, .32, .10, .96, .74], ['g', .52, -.36, .32, .14, 0, -.05]],
      mulus: 1, cukur: .9, cerah: .08, perona: .55, gincu: .22, warnaGincu: [.80, .30, .32], alis: .35 },
  };

  /* ---------- shader ---------- */
  const VQ = 'attribute vec2 p;varying vec2 u;uniform float uBalik;void main(){u=vec2(p.x*.5+.5,uBalik>0.?.5-p.y*.5:p.y*.5+.5);gl_Position=vec4(p,0.,1.);}';
  const F_KECIL = 'precision highp float;varying vec2 u;uniform sampler2D t;uniform vec2 d;void main(){gl_FragColor=.25*(texture2D(t,u+d*vec2(-.5,-.5))+texture2D(t,u+d*vec2(.5,-.5))+texture2D(t,u+d*vec2(-.5,.5))+texture2D(t,u+d*vec2(.5,.5)));}';
  const F_KABUR = `precision highp float;varying vec2 u;uniform sampler2D t;uniform vec2 d;void main(){vec4 c=texture2D(t,u)*.1964;
    c+=(texture2D(t,u+d*1.411)+texture2D(t,u-d*1.411))*.2969;c+=(texture2D(t,u+d*3.294)+texture2D(t,u-d*3.294))*.0945;c+=(texture2D(t,u+d*5.176)+texture2D(t,u-d*5.176))*.0104;gl_FragColor=c;}`;
  const F_LATAR = 'precision highp float;varying vec2 u;uniform sampler2D t,b;uniform float k,g;void main(){vec3 c=mix(texture2D(t,u).rgb,texture2D(b,u).rgb,k);gl_FragColor=vec4(c*(1.-g),1.);}';

  const V_MUKA = `attribute vec4 aP;attribute vec4 aS;attribute float aN;uniform vec2 uUk;uniform float uCermin;varying vec2 vS,vF;varying float vN;
    void main(){vS=aS.xy/uUk;vF=aS.zw;vN=aN;vec2 q=aP.xy/uUk*2.-1.;gl_Position=vec4(q.x*uCermin,-q.y,clamp(-aP.z*.22,-.98,.98),1.);}`;
  const F_MUKA = `precision highp float;varying vec2 vS,vF;varying float vN;uniform sampler2D uV,uBs,uBl,uK,uJ,uBb;
  uniform vec3 uKulit,uRef,uWG,uWJ;uniform vec4 uBibir;uniform float uKuat,uTua,uUban,uMulus,uCukur,uCerah,uGincu,uPerona,uBayang,uCelak,uAlis,uTebal,uDetail,uJeng,uJenis,uSisi,uRahang,uMerah,uDahi,uCincin,uToleh,uBuram;uniform vec2 uPx;
  float sm(float a,float b,float x){float t=clamp((x-a)/(b-a),0.,1.);return t*t*(3.-2.*t);}
  float Y(vec3 c){return dot(c,vec3(.299,.587,.114));}
  float gs(vec2 p,vec2 c,vec2 s){p=(p-c)/s;return exp(-.5*dot(p,p));}
  float kr(vec3 c){return (c.r-c.g)/(c.r+c.g+c.b+.12);}
  float hs(vec2 p){return fract(sin(dot(p,vec2(41.3,289.1)))*43758.5453);}
  void main(){
    vec3 c0=texture2D(uV,vS).rgb;vec2 F=vF,A=vec2(abs(F.x),F.y);
    float rr=length(vec2(F.x/1.22,(F.y-.36)/1.72));
    vec3 kabut=c0;if(uBuram>0.)kabut=texture2D(uBb,vS).rgb*(1.-.12*uBuram);
    if(rr>1.98||uKuat<.004){gl_FragColor=vec4(mix(c0,kabut,uBuram),1.);return;}
    vec3 bs=texture2D(uBs,vS).rgb,c=c0;vec4 tl=texture2D(uBl,vS);vec3 bl=tl.rgb/max(tl.a,.0008);float isi=sm(.42,.74,tl.a);bl=mix(bs,bl,sm(.0012,.01,tl.a));float yk=max(Y(uKulit),.08),y0=Y(c0),ybs=Y(bs),ybl=Y(bl);
    // seberapa mirip kulit pengguna
    vec3 cm=mix(c0,bs,.30);vec3 kn=uKulit/(uKulit.r+uKulit.g+uKulit.b+.06);float dk=max(length(bs/(bs.r+bs.g+bs.b+.06)-kn),length(cm/(cm.r+cm.g+cm.b+.06)-kn)*.85);
    float r=min(ybs,Y(cm)*1.08)/yk,oval=1.-sm(.70,.86,rr),dalam=1.-sm(.50,.70,rr);
    float dekat=length(bs-bl)/yk;float kulit=sm(.066,.028,dk)*sm(.22,.48,r)*sm(2.1,1.5,r)*(1.-sm(.80,1.0,rr))*sm(.50,.26,dekat);kulit*=sm(.0,.10,vN);float ks=kulit;kulit=max(kulit,.55*dalam*sm(.25,.55,r));
    float mata=max(gs(A,vec2(.5,.0),vec2(.155,.070)),0.);float mataK=sm(.32,.62,mata);
    float bx=F.x/.46,yb=uBibir.y,ruj=sm(1.04,1.24,F.y)*uRahang;
    // peta bibir: warna yang lebih merah daripada pipi, dibatasi daerah mulut
    float ta=uBibir.x,bw=uBibir.z+uRahang,ty=(F.y-mix(ta,bw,.5))/(max(.10,(bw-ta)*.5)+.05);float ty2=ty>0.?ty*.62:ty;float dae=sm(1.32,.92,length(vec2(bx,ty2)));
    float kb=mix(kr(c0),kr(bs),.45)-kr(uKulit);float lw=sm(.22,.62,kb/max(uMerah,.02));
    float busur=ta+.018*exp(-pow(F.x/.055,2.))+(yb-ta)*pow(min(abs(bx),1.),2.2),bawah=bw-(bw-yb)*pow(min(abs(bx),1.),2.4);
    float geo=sm(-.028,.022,F.y-busur)*sm(-.030,.024,bawah-F.y)*sm(1.04,.90,abs(bx));
    float bukanMulut=sm(.13,.30,y0/yk);bukanMulut*=1.-sm(.05,.0,kr(c0)+.012)*sm(.75,1.0,y0/yk)*step(.02,uRahang);
    float bibir=clamp(mix(lw*dae,geo*mix(1.,sm(.02,.22,kb/max(uMerah,.02)),sm(.035,.06,uMerah)),.42)+.35*lw*dae*geo,0.,1.)*bukanMulut;
    float bukan=(1.-mataK)*(1.-bibir);
    // 1. pencukuran: samakan bayangan jenggot dengan warna pipi
    vec3 ref=uKulit*(1.+uSisi*F.x*.55);
    float beda=length(bs-bl)/yk;float tepi=sm(.16,.34,beda);
    float gr=A.x/max(.02,1.10*sqrt(max(0.,1.-pow(max(F.y-.25,0.)/1.65,2.))));float jg=sm(.70,.94,F.y)*sm(1.07,.95,gr)*sm(2.02,1.88,F.y)*(1.-sm(.22,.62,bibir))*sm(.12,.45,vN);
    float lap=uCukur*uKuat*jg*max(kulit,sm(.11,.055,dk)*sm(2.,1.4,r));float lapB=lap*isi;
    vec3 dasar=bl;
    if(lap>.002){float yt=mix(ybl,max(ybl,Y(ref)*.90),.75);vec3 tgt=ref/max(Y(ref),.05)*yt;vec3 g=(tgt-bl)*lapB*.72;c+=g;dasar+=g;vec3 hf=c0-bs;c-=min(hf,vec3(0.))*lap*.75;}
    // 2. kulit mulus: selisih kecil terhadap warna sekitar dirapatkan, tepi yang jelas dibiarkan (tanpa lingkaran terang)
    float mu=uMulus*uKuat*kulit*bukan*isi;
    if(mu>.002){vec3 dv=c-dasar;float a=length(dv)/yk;c=dasar+dv*mix(1.,.24+.76*sm(.07,.27,a),mu*.92);}
    c*=1.+uCerah*uKuat*kulit;
    // 3. detail lebih kasar
    float dt=(uDetail+uTua*1.05)*uKuat*max(kulit,.35*dalam)*(1.-mataK);
    if(dt>.002){vec3 d1=vec3(y0-ybs),d2=vec3(ybs-ybl);c+=clamp(d1,-.10,.08)*dt*.60+clamp(d2,-.15,.08)*dt*.80;}
    // 4. menua: warna kulit pucat, keriput, bintik
    if(uTua>.001){
      float t=uTua*uKuat;vec2 q=vec2((F.x+1.5)/3.,(F.y+1.4)/3.8);q.y-=ruj/3.8;vec4 k=texture2D(uK,q);float l=sm(.14,.46,vN)*oval*mix(.40*dalam,1.,kulit);
      float g=Y(c);c=mix(c,vec3(g)*vec3(1.045,.995,.915),.30*t*oval*mix(.4*dalam,1.,kulit)*(1.-bibir*.4));
      c*=1.-k.r*l*t*vec3(.60,.70,.74);c+=k.g*l*t*(.17*uKulit+.03)*mix(1.,ybl/yk,.6);
      c=mix(c,c*vec3(.70,.55,.44),k.b*l*t*.80);c*=1.+(k.a-.502)*.75*t*l;
      c=mix(c,vec3(Y(c))*vec3(1.03,.96,.93),bibir*.45*t);
      float pinggirMata=gs(A,vec2(.5,.03),vec2(.27,.17))*(1.-mataK);c*=1.-pinggirMata*.13*t*vec3(.75,1.,1.);
    }
    // 5. uban: rambut & alis gelap menjadi putih keabu-abuan
    if(uUban>.001){
      float t=min(1.,uUban*uKuat);float kepala=sm(.60,.76,rr)*(1.-sm(uCincin-.40,uCincin,rr+.28*sm(-.6,.2,F.y)))*sm(.95,.35,F.y);
      float als=gs(A,vec2(.54,-.36),vec2(.34,.115));als=sm(.22,.55,als);
      float mirip=1.-sm(.12,.38,abs(ybs-Y(uRef))/yk);float gel=sm(.78,.46,mix(y0,ybs,.25)/yk);
      float jenuh=(max(max(bs.r,bs.g),bs.b)-min(min(bs.r,bs.g),bs.b))/yk;float h=kepala*gel*sm(.55,.20,jenuh)*mix(.80,1.,mirip)+als*sm(.86,.55,y0/yk)*.85*(1.-kepala);h=clamp(h,0.,1.)*t;
      float gb=clamp((y0-ybs)*2.4,-.17,.24)+clamp((ybs-Y(uRef))*.8,-.10,.16);float s=.86*yk+.14+gb;s+=(hs(floor(F*vec2(260.,40.)))-.5)*.05;vec3 ub=vec3(clamp(s,.05,.95))*vec3(1.0,.99,.975);c=mix(c,ub,h*.90);
    }
    if(uDahi>.001){
      float e=length(vec2(F.x/1.10,(F.y+.05)/1.30));float d=sm(1.12,.98,e)*max(sm(-.52,-.64,F.y),sm(.86,.95,A.x)*sm(.55,.30,F.y));float h=d*sm(.94,.68,mix(y0,ybs,.3)/yk)*uDahi*min(1.,uKuat*1.4);h=max(h,d*sm(-.78,-.96,F.y)*.88*uDahi*min(1.,uKuat*1.4));
      vec3 q=mix(ref*.93,bl,.75*sm(.12,.50,tl.a))*(1.-.16*sm(-.75,-1.15,F.y)-.12*sm(.84,1.04,A.x))*(1.+(hs(floor(F*220.))-.5)*.035);if(uTua>.001){vec4 k=texture2D(uK,vec2((F.x+1.5)/3.,(F.y+1.4)/3.8));q*=1.-k.r*.5*uTua;}c=mix(c,q,h);
    }
    // 6. alis
    if(uAlis>.001){
      float ax=A.x,tt=clamp((ax-.22)/.66,0.,1.),yc=-.335-.10*sin(min(1.,tt/.66)*1.571)+.075*max(0.,(tt-.62)/.38),th=.040*(1.-tt*.72)+.006;float d=abs(F.y-yc);
      float dA=sm(.16,.21,ax)*sm(.98,.90,ax)*sm(.25,.17,abs(F.y+.37));float pita=sm(th+.018,th-.010,d)*sm(.20,.27,ax)*sm(.90,.80,ax);
      float w=uAlis*uKuat;vec3 kulitan=mix(bl,ref*.93,.12);float gl=sm(1.0,.86,Y(c)/max(Y(kulitan),.05));c=mix(c,kulitan,dA*(1.-pita)*gl*w*.92);
      vec3 wa=uKulit*vec3(.30,.235,.215);c=mix(c,wa,pita*w*.62*(.82+.18*sin(F.x*420.+F.y*160.)));
    }
    if(uTebal>.001){
      float dA=gs(A,vec2(.54,-.35),vec2(.30,.075));dA=sm(.22,.6,dA)*uTebal*uKuat;vec2 e=uPx*vec2(1.,1.);vec3 m=c;m=min(m,texture2D(uV,vS+vec2(e.x*.030,-e.y*.030)).rgb);m=min(m,texture2D(uV,vS+vec2(-e.x*.030,-e.y*.034)).rgb);m=min(m,texture2D(uV,vS+vec2(0.,e.y*.034)).rgb);m=min(m,texture2D(uV,vS+vec2(e.x*.045,e.y*.012)).rgb);c=mix(c,m*.86,dA*.9);
    }
    // 7. riasan
    if(uPerona>.001){float g=gs(A,vec2(.68,.56),vec2(.24,.17))+.18*gs(F,vec2(0.,.70),vec2(.16,.12));c=mix(c,c*vec3(1.10,.80,.83)+vec3(.02,.0,.005),g*uPerona*uKuat*.62*kulit*isi);}
    if(uBayang>.001){float g=gs(A,vec2(.54,-.135),vec2(.215,.070))*(1.-mataK*.8)*sm(-.30,-.20,F.y);c=mix(c,c*vec3(.74,.55,.54),g*uBayang*uKuat*.72);float kl=gs(A,vec2(.5,-.235),vec2(.15,.03));c+=kl*uBayang*uKuat*.035;}
    if(uCelak>.001){
      float t=uCelak*uKuat*sm(.18,.50,vN)*(1.-sm(.10,.22,uToleh*F.x)*sm(.60,.72,A.x));float ring=gs(A,vec2(.5,-.015),vec2(.215,.105));float gl=sm(.66,.30,y0/yk);c*=1.-ring*gl*t*.36;
      vec2 a=vec2(.712,-.030),b=vec2(.895,-.125),pa=A-a,ba=b-a;float h=clamp(dot(pa,ba)/dot(ba,ba),0.,1.);float d=length(pa-ba*h);float g=sm(.022*(1.-h)+.006,.004*(1.-h),d);c=mix(c,uKulit*.13,g*t*.80);
      float put=mataK*sm(.55,.80,y0/yk);c+=put*t*.07;
    }
    if(uGincu>.001){float t=uGincu*uKuat*bibir;float rel=clamp(Y(c)/max(yk*.72,.05),.25,1.75);vec3 w=uWG*mix(1.,yk/.62,.8)*pow(rel,1.15);float kil=sm(1.15,1.6,rel)*.16;c=mix(c,w+kil,t*.74);}
    // 8. jenggot
    if(uJeng>.001){
      vec2 q=uJenis>.5?vec2((F.x+1.3)/2.6,(F.y+.25)/3.2):vec2((F.x+1.3)/2.6,(F.y+.25)/2.6);q.y-=ruj/(uJenis>.5?3.2:2.6);vec4 j=texture2D(uJ,q);vec2 la=uJenis>.5?j.ba:j.rg;
      float lg=mix(1.,clamp(ybl/yk,.45,1.35),.55)*yk/.62*(1.+uSisi*F.x*.4);float jauh=sm(.05,.17,uToleh*F.x)*sm(.50,.82,A.x);float a=la.y*uJeng*uKuat*sm(.08,.34,vN)*(1.-bibir*.92)*mix(1.,ks,jauh);
      float te=texture2D(uJ,q+vec2(0.,-.012)).a*0.;vec3 w=uWJ*(.16+1.42*la.x)*lg;c*=1.-.30*a*(1.-a);c=mix(c,w,clamp(a,0.,1.)*.97);
    }
    gl_FragColor=vec4(mix(clamp(c,0.,1.),kabut,uBuram),1.);
  }`;
  const V_TOPENG = `attribute vec4 aS;uniform vec2 uUk;varying vec2 vS,vF;void main(){vS=aS.xy/uUk;vF=aS.zw;gl_Position=vec4(vS*2.-1.,0.,1.);}`;
  const F_TOPENG = `precision highp float;varying vec2 vS,vF;uniform sampler2D uBs;uniform vec3 uKulit;
    float sm(float a,float b,float x){float t=clamp((x-a)/(b-a),0.,1.);return t*t*(3.-2.*t);}
    void main(){vec3 c=texture2D(uBs,vS).rgb;float yk=max(dot(uKulit,vec3(.299,.587,.114)),.08),y=dot(c,vec3(.299,.587,.114));vec3 d=c/(c.r+c.g+c.b+.06)-uKulit/(uKulit.r+uKulit.g+uKulit.b+.06);
      float ax=abs(vF.x),lebar=1.06*sqrt(max(0.,1.-pow(max(vF.y-.25,0.)/1.65,2.)));float w=sm(lebar+.05,lebar-.10,ax)*sm(1.90,1.72,vF.y)*sm(-1.25,-.95,vF.y);
      w*=mix(1.,.06,sm(.032,.075,length(d)))*mix(.10,1.,sm(.26,.46,y/yk));w=max(w,.0015);gl_FragColor=vec4(c*w,w);}`;
  const V_RAMBUT = `attribute vec4 aP;attribute vec2 aU;uniform vec2 uUk,uGes;uniform float uCermin,uMaju;varying vec2 vU;varying float vZ;void main(){vU=aU;vZ=aP.w;vec2 q=(aP.xy+uGes)/uUk*2.-1.;gl_Position=vec4(q.x*uCermin,-q.y,clamp(-(aP.z+uMaju)*.22,-.98,.98),1.);}`;
  const F_RAMBUT = `precision highp float;varying vec2 vU;varying float vZ;uniform sampler2D uR;uniform vec3 uW;uniform float uJenis,uAlfa,uCahaya,uSisi,uBias;uniform float uBayang;
  void main(){if(vU.x<0.||vU.x>1.||vU.y<0.||vU.y>1.)discard;vec4 t=texture2D(uR,vU,uBias);vec2 la=uJenis>.5?t.ba:t.rg;float a=la.y*uAlfa*vZ;
    if(uBayang>.5){gl_FragColor=vec4(0.,0.,0.,a*.34);return;}
    if(a<.004)discard;float l=la.x;vec3 w=uW*(.10+1.55*l)+vec3(.10,.095,.09)*smoothstep(.62,1.05,l);w*=uCahaya*(1.+uSisi*(vU.x-.5)*1.3);gl_FragColor=vec4(w*a,a);}`;

  /* ---------- jala ---------- */
  const NX = 66, NY = 84, BX0 = -2.6, BX1 = 2.6, BY0 = -3.1, BY1 = 3.3;
  const RNX = 40, RNY = 60;
  const DAE = [[-2.2, 2.2, -2.5, 4.3], [-2.2, 2.2, -2.6, 1.8]];
  // tinggi puncak siluet rambut palsu pada jarak ax dari tengah (dua model)
  const PUNCAK = [ax => -2.08 + .24 * Math.pow(ax / .85, 2.2), ax => -2.24 + .26 * Math.pow(ax / .95, 2.2)];
  function indeks(nx, ny) { const o = new Uint16Array((nx - 1) * (ny - 1) * 6); let k = 0; for (let j = 0; j < ny - 1; j++) for (let i = 0; i < nx - 1; i++) { const a = j * nx + i; o[k++] = a; o[k++] = a + nx; o[k++] = a + 1; o[k++] = a + 1; o[k++] = a + nx; o[k++] = a + nx + 1; } return o; }

  class Penyaring {
    constructor(canvas, opsi) {
      const sifat = Object.assign({ alpha: false, antialias: false, depth: true, stencil: false, preserveDrawingBuffer: false, powerPreference: 'high-performance' }, opsi || {}), gl = this.gl = canvas.getContext('webgl2', sifat) || canvas.getContext('webgl', sifat); if (!gl) throw new Error('WebGL tidak tersedia'); this.canvas = canvas; this.siap = false; this.kuat = 0; this.nama = null; this.atur = {}; this.ayun = { x: 0, v: 0, px: null, t: 0 }; this.lamaGPU = 0;     // lamanya GPU menyelesaikan satu gambar (ms)
      this.mulaiGL();
      canvas.addEventListener('webglcontextlost', e => { e.preventDefault(); this.mati = true; this.pagar = null; }); canvas.addEventListener('webglcontextrestored', () => { this.mati = false; this.mulaiGL(); this.pilih(this.nama, this.atur); if (this._gambar) this.pasangTekstur(); });
    }
    prog(v, f) {
      const gl = this.gl, s = (t, src) => { const o = gl.createShader(t); gl.shaderSource(o, src); gl.compileShader(o); if (!gl.getShaderParameter(o, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error('shader: ' + gl.getShaderInfoLog(o)); return o; };
      const p = gl.createProgram(); gl.attachShader(p, s(gl.VERTEX_SHADER, v)); gl.attachShader(p, s(gl.FRAGMENT_SHADER, f)); gl.linkProgram(p); if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error('program: ' + gl.getProgramInfoLog(p));
      const u = {}, a = {}; for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS) || 0; i < n; i++) { const x = gl.getActiveUniform(p, i); u[x.name] = gl.getUniformLocation(p, x.name); } for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_ATTRIBUTES) || 0; i < n; i++) { const x = gl.getActiveAttrib(p, i); a[x.name] = gl.getAttribLocation(p, x.name); } return { p, u, a };
    }
    mulaiGL() {
      const gl = this.gl; this.pKecil = this.prog(VQ, F_KECIL); this.pKabur = this.prog(VQ, F_KABUR); this.pLatar = this.prog(VQ, F_LATAR); this.pMuka = this.prog(V_MUKA, F_MUKA); this.pRambut = this.prog(V_RAMBUT, F_RAMBUT); this.pTopeng = this.prog(V_TOPENG, F_TOPENG); this.pLatarC = null; this.bL = null;
      this.bQ = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, this.bQ); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
      this.bM = gl.createBuffer(); this.dM = new Float32Array(NX * NY * 9); this.iM = gl.createBuffer(); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.iM); const ix = indeks(NX, NY); this.nM = ix.length; gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, ix, gl.STATIC_DRAW);
      this.bR = gl.createBuffer(); this.dR = new Float32Array(RNX * RNY * 6); this.iR = gl.createBuffer(); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.iR); const ir = indeks(RNX, RNY); this.nR = ir.length; gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, ir, gl.STATIC_DRAW);
      this.tV = this.tekstur(); this.fb = null; this.uk = null;
      this.gx = new Float32Array(NX * NY); this.gy = new Float32Array(NX * NY); this.gz = new Float32Array(NX * NY); this.dx = new Float32Array(NX * NY); this.dy = new Float32Array(NX * NY); this.nn = new Float32Array(NX * NY * 3);
      for (let j = 0, i = 0; j < NY; j++) for (let k = 0; k < NX; k++, i++) { const x = BX0 + (BX1 - BX0) * k / (NX - 1), y = BY0 + (BY1 - BY0) * j / (NY - 1), e = .07; this.gx[i] = x; this.gy[i] = y; this.gz[i] = zMuka(x, y); const a = (zMuka(x + e, y) - zMuka(x - e, y)) / (2 * e), b = (zMuka(x, y + e) - zMuka(x, y - e)) / (2 * e), q = 1 / Math.hypot(a, b, 1); this.nn[i * 3] = -a * q; this.nn[i * 3 + 1] = -b * q; this.nn[i * 3 + 2] = q; }
      this.kunciBentuk = ''; this.kunciTetap = ''; this.kunciR = '';
    }
    tekstur(mip) { const gl = this.gl, t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, mip ? gl.LINEAR_MIPMAP_LINEAR : gl.LINEAR); return t; }
    // aset: {keriput, jenggot, rambut}: tiap entri 4 gambar abu-abu 1024x1024 yang disatukan menjadi satu tekstur RGBA
    async muat(aset) { this.pakaiGambar(await Penyaring.urai(aset)); }
    pakaiGambar(g) { this._gambar = g; this.pasangTekstur(); this.siap = true; }
    // nilai aset boleh alamat gambar atau Blob; Blob dipakai di halaman situs karena tidak terhalang aturan gambar situs itu
    static async urai(aset) {
      const baca = async src => { let im; if (typeof src === 'string') { im = new Image(); im.src = src; await (im.decode ? im.decode() : new Promise((r, j) => { im.onload = r; im.onerror = j; })); } else im = await createImageBitmap(src); const c = document.createElement('canvas'); c.width = im.naturalWidth || im.width; c.height = im.naturalHeight || im.height; const x = c.getContext('2d', { willReadFrequently: true }); x.drawImage(im, 0, 0); if (im.close) im.close(); const d = x.getImageData(0, 0, c.width, c.height).data; c.width = c.height = 1; return d; };
      const g = {};
      for (const n in aset) { const d = await baca(aset[n]), S = 1024, o = new Uint8Array(S * S * 4); /* susunan 2x2 */ for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) { const k = (y * S + x) * 4; o[k] = d[(y * 2 * S + x) * 4]; o[k + 1] = d[(y * 2 * S + x + S) * 4]; o[k + 2] = d[((y + S) * 2 * S + x) * 4]; o[k + 3] = d[((y + S) * 2 * S + x + S) * 4]; } g[n] = o; }
      return g;
    }
    lepas() { this.mati = true; this.siap = false; const x = this.gl.getExtension('WEBGL_lose_context'); if (x) x.loseContext(); }
    pasangTekstur() { const gl = this.gl; this.tex = {}; for (const n in this._gambar) { const t = this.tex[n] = this.tekstur(true); gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1024, 1024, 0, gl.RGBA, gl.UNSIGNED_BYTE, this._gambar[n]); gl.generateMipmap(gl.TEXTURE_2D); void t; } }
    ukuran(w, h) {
      if (this.uk && this.uk[0] === w && this.uk[1] === h) return; const gl = this.gl; this.uk = [w, h]; if (this.canvas.width !== w) this.canvas.width = w; if (this.canvas.height !== h) this.canvas.height = h;
      const f = Math.max(1, Math.max(w, h) / 480), a = [Math.max(8, Math.round(w / f)), Math.max(8, Math.round(h / f))], b = [a[0] >> 1, a[1] >> 1]; if (this.fb) for (const o of this.fb) { gl.deleteFramebuffer(o.f); gl.deleteTexture(o.t); }
      this.fb = [a, a, b, b, a, b].map(([w, h]) => { const t = this.tekstur(); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, null); const f = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, f); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0); return { t, f, w, h }; }); gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    }
    lintas(P, ke, tex, set) { const gl = this.gl; gl.bindFramebuffer(gl.FRAMEBUFFER, ke ? ke.f : null); gl.viewport(0, 0, ke ? ke.w : this.canvas.width, ke ? ke.h : this.canvas.height); gl.useProgram(P.p); gl.bindBuffer(gl.ARRAY_BUFFER, this.bQ); gl.enableVertexAttribArray(P.a.p); gl.vertexAttribPointer(P.a.p, 2, gl.FLOAT, false, 0, 0); tex.forEach((t, i) => { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, t); }); gl.uniform1i(P.u.t, 0); if (P.u.b) gl.uniform1i(P.u.b, 1); gl.uniform1f(P.u.uBalik, ke ? 0 : 1); set(P.u); gl.drawArrays(gl.TRIANGLES, 0, 3); gl.disableVertexAttribArray(P.a.p); }
    pilih(nama, atur) { this.nama = nama; this.atur = atur || {}; this.kunciBentuk = ''; }
    // geseran bentuk tiap titik jala untuk filter & kekuatan sekarang
    hitungBentuk(kuat) {
      const f = FILTER[this.nama], kunci = this.nama + kuat.toFixed(3); if (kunci === this.kunciBentuk) return; this.kunciBentuk = kunci; const { gx, gy, dx, dy } = this; dx.fill(0); dy.fill(0); if (!f || !f.bentuk) return;
      for (const [j, cx, cy, sx, sy, a, b] of f.bentuk) for (let i = 0; i < gx.length; i++) { const sg = gx[i] < 0 ? -1 : 1, x = cx > 0 ? Math.abs(gx[i]) : gx[i], u = (x - cx) / sx, v = (gy[i] - cy) / sy, q = u * u + v * v; if (q > 16) continue; const w = Math.exp(-.5 * q) * kuat, m = cx > 0 ? sg : 1; if (j === 'g') { dx[i] += w * a * (cx > 0 ? m : 1); dy[i] += w * b; } else { dx[i] += w * (x - cx) * (a - 1) * m; dy[i] += w * (gy[i] - cy) * (b - 1); } }
    }
    // sumber: video/canvas/gambar ukuran w x h. m: {P, bentuk, rahang, alfa} atau null. o: {cermin, buram, kuat}
    gambar(sumber, w, h, m, o) {
      if (this.mati) return; const gl = this.gl; this.ukuran(w, h); o = o || {}; const cermin = o.cermin ? -1 : 1; gl.disable(gl.BLEND); gl.disable(gl.DEPTH_TEST); gl.disable(gl.CULL_FACE);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, this.tV); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, sumber);
      const [A, B, C, D] = this.fb, aktif = m && m.alfa > .003 && this.nama && FILTER[this.nama], iod = aktif ? m.P.s : w * .22, buram = o.buram || 0;
      this.lintas(this.pKecil, A, [this.tV], u => gl.uniform2f(u.d, 1 / w * (w / A.w) * .5, 1 / h * (h / A.h) * .5));
      const s1 = Math.max(.35, iod * A.w / w * .032 / 1.9);
      this.lintas(this.pKabur, B, [A.t], u => gl.uniform2f(u.d, s1 / A.w, 0)); this.lintas(this.pKabur, A, [B.t], u => gl.uniform2f(u.d, 0, s1 / A.h));
      const [, , , , E, F2] = this.fb, dua = (dari, ke, r) => { this.lintas(this.pKabur, C, [dari.t], u => gl.uniform2f(u.d, r / C.w, 0)); this.lintas(this.pKabur, ke, [C.t], u => gl.uniform2f(u.d, 0, r / C.h)); };
      if (buram > 0) { const r = Math.max(3, C.w * .02); dua(A, F2, r); dua(F2, F2, r * 1.6); dua(F2, F2, r * 1.6); }          // gambar buram untuk seluruh layar
      if (aktif && buram < .99) { this.siapkanJala(m, o); this.topeng(w, h, m); dua(E, D, Math.max(.5, iod * C.w / w * .125 / 1.9)); }   // rata-rata kulit sekitar
      // latar (cermin lewat koordinat)
      gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.viewport(0, 0, w, h); gl.clearDepth(1); gl.clear(gl.DEPTH_BUFFER_BIT);
      this.latar(cermin, buram);
      if (aktif && buram < .99) { this.muka(w, h, m, cermin, o); this.rambut(w, h, m, cermin, o); }
      if (gl.fenceSync && !this.tanpaPagar) { if (this.pagar) gl.deleteSync(this.pagar); this.pagar = gl.fenceSync(gl.SYNC_GPU_COMMANDS_COMPLETE, 0); this.tPagar = performance.now(); gl.flush(); }
    }
    // true selama GPU belum selesai menggambar gambar sebelumnya. Kerja baru ditunda, karena antrean GPU yang menumpuk membuat seluruh layar HP macet
    sibuk() {
      const gl = this.gl, s = this.pagar; if (!s || this.mati) return false;
      const l = performance.now() - this.tPagar; if (gl.getSyncParameter(s, gl.SYNC_STATUS) === gl.UNSIGNALED) { if (l < 4000) return true; this.tanpaPagar = true; } else this.lamaGPU = l;
      gl.deleteSync(s); this.pagar = null; return false;
    }
    latar(cermin, buram) {
      const gl = this.gl, P = this.pLatarC || (this.pLatarC = this.prog('attribute vec2 p;varying vec2 u;uniform float c;void main(){u=vec2(p.x*c*.5+.5,.5-p.y*.5);gl_Position=vec4(p,.999,1.);}', F_LATAR)); gl.useProgram(P.p); gl.bindBuffer(gl.ARRAY_BUFFER, this.bQ); gl.enableVertexAttribArray(P.a.p); gl.vertexAttribPointer(P.a.p, 2, gl.FLOAT, false, 0, 0);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, this.tV); gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, this.fb[5].t); gl.uniform1i(P.u.t, 0); gl.uniform1i(P.u.b, 1); gl.uniform1f(P.u.c, cermin); gl.uniform1f(P.u.k, buram); gl.uniform1f(P.u.g, buram * .12); gl.drawArrays(gl.TRIANGLES, 0, 3); gl.disableVertexAttribArray(P.a.p);
    }
    // koordinat baku -> koordinat wajah pengguna (letak alis, bibir, dagu, bukaan mulut)
    keWajah(B, rahang, x, y) {
      const al = B.al, bi = B.bi, da = B.da; let Y = y < -.36 ? al + (y + .36) : y < 0 ? y * (al / -.36) : y < 1.1 ? y * (bi / 1.1) : bi + (y - 1.1) * (da - bi) / .76; if (y > 1.86) Y = da + (y - 1.86);
      if (rahang > .004 && y > 1.06) { const ax = Math.abs(x); Y += rahang * halus(1.08, 1.26, y) * (1 - halus(.45, 1.05, ax)) * (1 - halus(1.9, 2.7, y)); } return Y;
    }
    // rasio lebar wajah pengguna terhadap baku pada tinggi y
    rasioLebar(L, y) { if (!L) return 1; const t = jepit((y - .15) / .15, 0, 8.999), i = t | 0, v = L[i] + (t - i) * (L[i + 1] - L[i]); return 1 + (v - 1) * halus(-.9, .1, y) * (1 - halus(1.7, 2.6, y)); }
    siapkanJala(m, o) {
      const gl = this.gl, kuat = this._kuat = (o.kuat === undefined ? 1 : o.kuat) * m.alfa, b = m.bentuk || {}, B = this._B = { al: jepit(b.alis === undefined ? -.36 : b.alis, -.48, -.25), bi: jepit(b.bibir || 1.1, .88, 1.30), da: 0 }; B.da = jepit(b.dagu || B.bi + .74, B.bi + .58, B.bi + .90); this.hitungBentuk(kuat);
      const { gx, gy, gz, dx, dy, nn, dM } = this, rahang = this._rahang = Math.round((m.rahang || 0) * 100) / 100, LB = b.lebar, n = gx.length, T = this.tetap || (this.tetap = new Float32Array(n * 5));
      const kunci = this.kunciBentuk + '|' + rahang + '|' + B.al.toFixed(3) + '|' + B.bi.toFixed(3) + '|' + B.da.toFixed(3) + '|' + (LB ? LB.map(v => v.toFixed(3)).join() : '');
      if (kunci !== this.kunciTetap) {
        this.kunciTetap = kunci; const lx = (x, y) => { const r = this.rasioLebar(LB, y), ax = Math.abs(x); return x * (1 + (r - 1) * halus(.45, .95, ax) * (1 - halus(1.6, 2.5, ax))); };
        for (let i = 0, k = 0; i < n; i++, k += 5) {
          const x = gx[i], y = gy[i]; T[k] = lx(x, y); T[k + 1] = this.keWajah(B, rahang, x, y); T[k + 2] = gz[i] - (rahang && y > 1.1 ? rahang * .2 * halus(1.1, 1.4, y) * (1 - halus(.5, 1.1, Math.abs(x))) : 0);
          if (dx[i] || dy[i]) { T[k + 3] = lx(x + dx[i], y + dy[i]); T[k + 4] = this.keWajah(B, rahang, x + dx[i], y + dy[i]); } else { T[k + 3] = T[k]; T[k + 4] = T[k + 1]; }
          dM[i * 9 + 6] = x; dM[i * 9 + 7] = y;
        }
      }
      const P = m.P, [r0, r1, r2, r3, r4, r5, r6, r7, r8] = P.R, J = M.JARAK, C = M.PUSAT;
      for (let i = 0, k = 0, t = 0; i < n; i++, t += 5, k += 9) {
        const Z = T[t + 2] - C[2]; let X = T[t] - C[0], Y = T[t + 1] - C[1], f = P.s * J / (J - (r6 * X + r7 * Y + r8 * Z)); dM[k + 4] = P.tx + (r0 * X + r1 * Y + r2 * Z) * f; dM[k + 5] = P.ty + (r3 * X + r4 * Y + r5 * Z) * f;
        X = T[t + 3] - C[0]; Y = T[t + 4] - C[1]; const q = r6 * X + r7 * Y + r8 * Z; f = P.s * J / (J - q); dM[k] = P.tx + (r0 * X + r1 * Y + r2 * Z) * f; dM[k + 1] = P.ty + (r3 * X + r4 * Y + r5 * Z) * f; dM[k + 2] = q; dM[k + 8] = r6 * nn[i * 3] + r7 * nn[i * 3 + 1] + r8 * nn[i * 3 + 2];
      }
      gl.bindBuffer(gl.ARRAY_BUFFER, this.bM); gl.bufferData(gl.ARRAY_BUFFER, dM, gl.STREAM_DRAW);
    }
    topeng(w, h, m) {
      const gl = this.gl, P = this.pTopeng, U = P.u, E = this.fb[4], K = (m.bentuk && m.bentuk.kulit) || [190, 145, 118]; gl.bindFramebuffer(gl.FRAMEBUFFER, E.f); gl.viewport(0, 0, E.w, E.h); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT); gl.useProgram(P.p); gl.bindBuffer(gl.ARRAY_BUFFER, this.bM); gl.enableVertexAttribArray(P.a.aS); gl.vertexAttribPointer(P.a.aS, 4, gl.FLOAT, false, 36, 16); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.iM);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, this.fb[0].t); gl.uniform1i(U.uBs, 0); gl.uniform2f(U.uUk, w, h); gl.uniform3f(U.uKulit, K[0] / 255, K[1] / 255, K[2] / 255); gl.drawElements(gl.TRIANGLES, this.nM, gl.UNSIGNED_SHORT, 0); gl.disableVertexAttribArray(P.a.aS);
    }
    muka(w, h, m, cermin, o) {
      const gl = this.gl, f = FILTER[this.nama], P = this.pMuka, U = P.u, kuat = this._kuat, b = m.bentuk || {}, B = this._B, rahang = this._rahang;
      gl.useProgram(P.p); gl.bindBuffer(gl.ARRAY_BUFFER, this.bM); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.iM); const S = 36; for (const [n, s, of] of [['aP', 4, 0], ['aS', 4, 16], ['aN', 1, 32]]) { gl.enableVertexAttribArray(P.a[n]); gl.vertexAttribPointer(P.a[n], s, gl.FLOAT, false, S, of); }
      [this.tV, this.fb[0].t, this.fb[3].t, this.tex.keriput, this.tex.jenggot, this.fb[5].t].forEach((t, i) => { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, t); }); gl.uniform1i(U.uV, 0); gl.uniform1i(U.uBs, 1); gl.uniform1i(U.uBl, 2); gl.uniform1i(U.uK, 3); gl.uniform1i(U.uJ, 4); gl.uniform1i(U.uBb, 5); gl.uniform1f(U.uBuram, o.buram || 0);
      const K = b.kulit || [190, 145, 118], s1 = (n, v) => { if (U[n] !== undefined) gl.uniform1f(U[n], v || 0); }, at = this.atur, ada = k => at[k] === undefined ? 1 : at[k];
      gl.uniform2f(U.uUk, w, h); gl.uniform1f(U.uCermin, cermin); gl.uniform3f(U.uKulit, K[0] / 255, K[1] / 255, K[2] / 255); const H = b.rambut || [K[0] * .22, K[1] * .2, K[2] * .2]; gl.uniform3f(U.uRef, H[0] / 255, H[1] / 255, H[2] / 255);
      const skB = y => y < 0 ? y : y < B.bi ? y * 1.1 / B.bi : 1.1 + (y - B.bi) * .76 / (B.da - B.bi); gl.uniform4f(U.uBibir, skB(b.bibirAtas || B.bi - .11), 1.1, skB(b.bibirBawah || B.bi + .19), 0); s1('uToleh', Math.atan2(m.P.R[2], m.P.R[8])); s1('uCincin', b.latar !== undefined && b.latar < .42 ? 1.30 : 1.78); s1('uDahi', f.dahi && ada('rambut')); s1('uMerah', (b.bibirMerah || 14) / 255);
      s1('uKuat', kuat); s1('uTua', f.tua); s1('uUban', f.uban && f.uban * ada('uban')); s1('uMulus', f.mulus); s1('uCukur', f.cukur); s1('uCerah', f.cerah); const rias = ada('riasan'); s1('uGincu', f.gincu && f.gincu * rias); s1('uPerona', f.perona && f.perona * rias); s1('uBayang', f.bayangMata && f.bayangMata * rias); s1('uCelak', f.celak && f.celak * rias); s1('uAlis', f.alis); s1('uTebal', f.alisTebal); s1('uDetail', f.detail); s1('uJeng', f.jenggot && f.jenggot * ada('jenggot')); s1('uJenis', f.jenis); s1('uSisi', jepit(b.sisi || 0, -.5, .5)); s1('uRahang', rahang * .76 / (B.da - B.bi));
      gl.uniform3fv(U.uWG, f.warnaGincu || [.7, .2, .25]); gl.uniform3fv(U.uWJ, f.warnaJenggot || [.1, .08, .07]); if (U.uPx) gl.uniform2f(U.uPx, m.P.s / w, m.P.s / h);
      gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LEQUAL); gl.depthMask(true); gl.drawElements(gl.TRIANGLES, this.nM, gl.UNSIGNED_SHORT, 0); for (const n of ['aP', 'aS', 'aN']) gl.disableVertexAttribArray(P.a[n]); gl.disable(gl.DEPTH_TEST);
    }
    rambut(w, h, m, cermin, o) {
      const f = FILTER[this.nama], gl = this.gl; if (!f.rambut || this.atur.rambut === 0) return; const j = f.jenisRambut, D = DAE[j], P = m.P, dR = this.dR, b = m.bentuk || {}, B = this._B, kuat = m.alfa;
      // ayunan ujung rambut: pegas teredam mengikuti gerak kepala
      const t = o.waktu === undefined ? performance.now() / 1000 : o.waktu, ay = this.ayun, dt = jepit(t - ay.t, .001, .05), hx = P.tx / P.s; if (ay.px === null || t - ay.t > .4 || Math.abs(hx - ay.px) > 1.2) { ay.x = ay.v = 0; } else { const dor = -(hx - ay.px) * 5.5; ay.v += (-70 * ay.x - 7.5 * ay.v) * dt + dor * 1.4; ay.x = jepit(ay.x + ay.v * dt, -.5, .5); } ay.px = hx; ay.t = t;
      const lb = b.lebar ? jepit((b.lebar[3] + b.lebar[4] + b.lebar[5]) / 3 + .03, .94, 1.10) : 1, kr = j + '|' + lb.toFixed(3) + '|' + B.al.toFixed(3), TR = this.tetapR || (this.tetapR = new Float32Array(RNX * RNY * 4));
      if (kr !== this.kunciR) {
        this.kunciR = kr; let k = 0;
        for (let y = 0; y < RNY; y++) for (let x = 0; x < RNX; x++, k += 4) {
          const X = D[0] + (D[1] - D[0]) * x / (RNX - 1), Y = D[2] + (D[3] - D[2]) * y / (RNY - 1), ax = Math.abs(X), Yr = Math.min(Y, .95), z = Math.max(zMuka(jepit(X, -1.12, 1.12), jepit(Yr, -1.9, .95)) + .07, -.46 - .10 * Math.max(0, ax - 1.1));
          let Yk = Yr < 0 ? (Yr < -.36 ? B.al + Yr + .36 : Yr * B.al / -.36) : Yr, zp = z, pudar = 1; const at = -1.08 + .55 * Math.pow(Math.min(1, ax / .95), 2.4), pk = PUNCAK[j](ax);
          if (Y < at && ax < 1.5) {                 // bagian atas mengikuti kubah kepala: dari garis rambut melengkung ke ubun-ubun
            const tg = at - pk, f = (at - Y) / tg, g = Math.min(f, 1) * 1.5708, ku = 1 - halus(.95, 1.5, ax), dalam = 1.25 * (1 - (ax / 1.75) ** 2) * ku, tinggi = tg * (1 + .21 * ku), lurus = (at - Y) * (1 - ku) + ku * (tinggi * Math.sin(g) + Math.max(0, f - 1) * tg * .9);
            Yk = (at < -.36 ? at + B.al + .36 : at * B.al / -.36) - lurus; const z0 = Math.max(zMuka(jepit(X, -1.12, 1.12), at) + .07, -.46 - .10 * Math.max(0, ax - 1.1)); zp = ku * (z0 - dalam * (1 - Math.cos(g))) + (1 - ku) * z; pudar = 1 - halus(1.03, 1.13, f);
          }
          TR[k] = X * lb * (1 + .05 * halus(-.9, -1.8, Y)); TR[k + 1] = Yk; TR[k + 2] = zp; TR[k + 3] = Math.max(0, Y - .95); const q = (y * RNX + x) * 6; dR[q + 3] = pudar; dR[q + 4] = x / (RNX - 1); dR[q + 5] = y / (RNY - 1);
        }
      }
      const [r0, r1, r2, r3, r4, r5, r6, r7, r8] = P.R, J = M.JARAK, C = M.PUSAT;
      for (let i = 0, t4 = 0, k = 0; i < RNX * RNY; i++, t4 += 4, k += 6) {
        const X = TR[t4] - C[0], Y = TR[t4 + 1] - C[1], Z = TR[t4 + 2] - C[2], q = r6 * X + r7 * Y + r8 * Z, fk = P.s * J / (J - q); let u = P.tx + (r0 * X + r1 * Y + r2 * Z) * fk, v = P.ty + (r3 * X + r4 * Y + r5 * Z) * fk; const L = TR[t4 + 3];
        if (L > 0) { const g = halus(0, 1.1, L) * .85, gx = r1 * (1 - g), gy = r4 * (1 - g) + g, n = Math.hypot(gx, gy) || 1; u += gx / n * L * P.s + P.s * ay.x * L * L * .11; v += gy / n * L * P.s; }
        dR[k] = u; dR[k + 1] = v; dR[k + 2] = q;
      }
      const p = this.pRambut, U = p.u; gl.useProgram(p.p); gl.bindBuffer(gl.ARRAY_BUFFER, this.bR); gl.bufferData(gl.ARRAY_BUFFER, dR, gl.STREAM_DRAW); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.iR); gl.enableVertexAttribArray(p.a.aP); gl.vertexAttribPointer(p.a.aP, 4, gl.FLOAT, false, 24, 0); gl.enableVertexAttribArray(p.a.aU); gl.vertexAttribPointer(p.a.aU, 2, gl.FLOAT, false, 24, 16);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, this.tex.rambut); gl.uniform1i(U.uR, 0); gl.uniform2f(U.uUk, w, h); gl.uniform1f(U.uCermin, cermin); gl.uniform1f(U.uJenis, j); gl.uniform1f(U.uAlfa, halus(0, .9, kuat) * (1 - (o.buram || 0))); const te = jepit((b.terang || 150) / 165, .3, 1.35); gl.uniform1f(U.uCahaya, te); gl.uniform1f(U.uSisi, jepit(b.sisi || 0, -.5, .5) * 1); gl.uniform3fv(U.uW, this.atur.warna || f.warnaRambut);
      gl.enable(gl.BLEND); gl.enable(gl.DEPTH_TEST); gl.depthMask(false); gl.depthFunc(gl.LEQUAL);
      // bayangan lembut rambut pada wajah
      gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA); gl.uniform1f(U.uBayang, 1); gl.uniform1f(U.uBias, 4.2); gl.uniform1f(U.uMaju, .25); gl.uniform2f(U.uGes, 0, P.s * .05); gl.drawElements(gl.TRIANGLES, this.nR, gl.UNSIGNED_SHORT, 0);
      gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); gl.uniform1f(U.uBayang, 0); gl.uniform1f(U.uBias, -.35); gl.uniform1f(U.uMaju, .16); gl.uniform2f(U.uGes, 0, 0); gl.drawElements(gl.TRIANGLES, this.nR, gl.UNSIGNED_SHORT, 0);
      gl.depthMask(true); gl.disable(gl.DEPTH_TEST); gl.disable(gl.BLEND); gl.disableVertexAttribArray(p.a.aP); gl.disableVertexAttribArray(p.a.aU);
    }
  }
  G.Penyaring = Penyaring; G.FILTER = FILTER;
})(typeof window !== 'undefined' ? window : globalThis);
