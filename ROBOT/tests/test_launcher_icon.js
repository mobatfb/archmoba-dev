const assert=require("node:assert/strict"),fs=require("node:fs"),vm=require("node:vm"),path=require("node:path");
const html=fs.readFileSync(path.join(__dirname,"../brain/base.html"),"utf8");
const start=html.indexOf("function renderRobotFace("),end=html.indexOf("function sleep()",start);
assert(start>=0&&end>start);
let fill=[],color="",g={fillRect(...a){fill.push([this.fillStyle,...a]);},beginPath(){},moveTo(){},quadraticCurveTo(){},stroke(){},rect(){},ellipse(){},roundRect(){},fill(){fill.push([this.fillStyle,"eye"]);}};
let c={window:{robotAppearance:()=>({shape:"square",scale:1})},eyeColor:"#ffda69",art:{cells:Array(576).fill(null),size:.2,x:.76,y:.64},document:{createElement:()=>({getContext:()=>g,toDataURL:()=> "data:image/png;base64,example"})}};
c.art.cells[123]="#65e7ff";vm.createContext(c);vm.runInContext(html.slice(start,end),c);vm.runInContext("renderRobotFace(test,256,256,false,true)",Object.assign(c,{test:g}));
assert(fill.some(x=>x[0]==="#ffda69"&&x[1]==="eye"));assert(fill.some(x=>x[0]==="#65e7ff"));assert.equal(vm.runInContext("renderLauncherPng()",c),"example");console.log("Shared face renderer and PNG path passed");
