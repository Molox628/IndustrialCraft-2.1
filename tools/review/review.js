"use strict";
const D = JSON.parse(document.getElementById("measurements").textContent);
const $ = s => document.querySelector(s);
const esc = s => String(s).replace(/[&<>"']/g, m => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[m]));
const n = v => Number(v).toLocaleString("ru-RU");
const ratio = (a,b) => (100*a/b).toLocaleString("ru-RU",{maximumFractionDigits:2})+"%";
const same = (a,b) => JSON.stringify(a)===JSON.stringify(b);
const nav = {panels:"Окна",items:"Предметы",scenes:"В игре",line:"Первая линия"};
const portName = {fabric:"Fabric",neoforge:"NeoForge"};
const filters = {
 panels:{all:"Все окна",bars:"С индикаторами",held:"Ручные устройства",slots:"С фильтрами слотов",changed:"По числу отличий в пикселях"},
 items:{all:"Все предметы",different:"Текст отличается",image:"Значок отличается",big:"Заметно отличаются значки",pose:"Разное положение в руке",armor:"Строки специальной брони",exact:"Текст и значок совпали"},
 scenes:{all:"Все снимки",hands:"Руки и ящики",equipment:"Экипировка",effects:"Свет и эффекты"},
 line:{all:"Контрольные точки"}
};
const attrLabel = {armor_match:"Числа защиты совпадают. Отличается запись характеристик Minecraft.",
 attack_match:"Урон и скорость атаки совпадают. Minecraft изменил формат системных строк.",
 radiation_warning:"Порт добавляет предупреждение о радиоактивности.",
 legacy_machine:"В русском интерфейсе переведено сообщение о режиме Classic.",
 milk:"Название молока переведено на русский язык.",
 tank:"Изменена подпись ёмкости бака и его содержимого.",
 rotor:"Добавлены диаметр, эффективность и ресурс ротора.",
 pipe:"Подсказки о соединении и пропускной способности переведены на русский язык.",
 cover:"Скорость откачки показана по-русски."};
const gauges={bar:"Энергия",bolt:"Энергия",progress:"Процесс",heat:"Нагрев",inlet:"Вход",outlet:"Выход",fuel:"Топливо"};
const states = {pause:"Остановка дробителя",restart_loaded:"Возобновление",collected:"Две порции меди",restart_empty:"Проверка выдачи",idle:"Холостой ход",charged:"Зарядка аккумулятора",restart_charged:"После загрузки",discharged:"Возврат энергии"};
const notes = {
 pause:"Сервер остановлен во время обработки сырой меди. В машине остаётся один входной предмет.",
 restart_loaded:"Восстановились запас топлива, энергия и прогресс дробления. Материал остался в слоте.",
 collected:"Один кусок сырой меди дал две порции дроблёной руды. Готовая продукция перемещена к игроку.",
 restart_empty:"После повторного входа выход пуст. Ещё один Shift-клик не принёс дополнительной меди.",
 idle:"Линия без топлива и сырья. Заряд остался на месте.",
 charged:"Запас BatBox перешёл в пятый аккумулятор. Дробитель сохранил собственный запас.",
 restart_charged:"После сохранения заряд остался в аккумуляторе. Дважды получить его не удалось.",
 discharged:"Заряд вернулся в BatBox. Все 4 000 EU учтены, включая 600 EU на дробление."
};
const sceneNames = {active:"Машины в работе",arrival:"Прибытие к телепорту",ready:"Телепорт готов",machines:"Освещение машин",dark:"После выключения",
 "box-main":"Ящик в основной руке","box-off":"Ящик во второй руке","box-main-open":"Открыт основной ящик","box-off-open":"Открыт второй ящик",
 hammer:"Кузнечный молот",saber:"Наносабля",sprayer:"Распылитель",wrench:"Гаечный ключ",attached:"Прикреплённый ранец",diamond:"Алмазная броня",
 goggles:"Прибор ночного видения",marked:"Маркировка",mounted:"Верхом",nano:"Наноброня","nano-low":"Наноброня с малым зарядом",
 "pack-idle":"Ранец в ожидании","pack-ready":"Ранец готов",quantum:"Квантовая броня","quantum-low":"Квантовая броня с малым зарядом",shielded:"Защитная экипировка"};
let loader="fabric", tab="panels", current=0, filter="all", word="", pct="", stacked=false, displaySlots=false, chosen=null, advanced=false, frame=50;
let list=[], subset=[];
const port=()=>D.ports[loader];
const button=(cls,action,label,on)=>'<button class="'+cls+'" data-act="'+action+'"'+(on===undefined?'':' aria-pressed="'+on+'"')+'>'+esc(label)+'</button>';
const metric=(val,label,cl='')=>'<div class="metric"><strong class="'+cl+'">'+esc(val)+'</strong><small>'+esc(label)+'</small></div>';
const link=(url,label)=>'<a href="'+esc(url)+'" target="_blank" rel="noopener">'+esc(label)+' ↗</a>';
const group=inner=>'<div class="group">'+inner+'</div>';
const cap=(title,url)=>'<div class="cap"><h3>'+esc(title)+'</h3>'+link(url,"Исходный кадр")+'</div>';
const itemVariant = v => v.replace(/^charge=(\d+)$/,(_,x)=>n(x)+" EU").replace(/^seed=/,"Семена · ");
function sprite(i,scale=1,which=loader,lazy=true){
 const part=i%240, page=Math.floor(i/240), sheet=which==="reference"?"reference":loader;
 const x=32+part%20*44, y=32+Math.floor(part/20)*44, size=32*scale;
 return '<span class="sprite" style="width:'+size+'px;height:'+size+'px"><img '+(lazy?'loading="lazy" ':'')+'alt="" src="'+sheet+'/icons/icons-'+page+'.png" style="left:'+(-x)+'px;top:'+(-y)+'px;transform-origin:'+x+'px '+y+'px;transform:scale('+scale+')"></span>';
}
function records(){
 if(tab==="panels")return port().panels.map((v,i)=>({...v,i,subtitle:v.dims.join(" × ")+" · "+(v.id.startsWith("held_")?"Предмет":"Блок")}));
 if(tab==="items")return port().items.map((v,i)=>({...v,i,name:v.tips[0][0],subtitle:itemVariant(v.variant)||v.id.split(":")[1],changed:!same(v.tips[0],D.catalog[i][0])}));
 if(tab==="line")return port().markers.map((v,i)=>({...v,i,name:states[v.event],subtitle:"Такт мира "+v.tick,id:v.event}));
 const scenes=[];
 const types={hands:"Руки",equipment:"Экипировка",effects:"Эффекты"};
 for(const [section,shots] of Object.entries({...D.scenes,effects:["active","arrival","ready","machines","dark"].map(k=>"effects-"+k+".png")})){
  for(const file of shots){
   const k=file.slice(section.length+1,-4), base=k.replace(/-(first|third)$/,"");
   const suffix=k.endsWith("-first")?" · от первого лица":k.endsWith("-third")?" · от третьего лица":"";
   scenes.push({id:file.slice(0,-4),i:scenes.length,file,section,name:(sceneNames[base]||base)+suffix,subtitle:types[section]});
  }
 }
 return scenes;
}
const norm=s=>s.toLowerCase().replaceAll("ё","е");
function matches(r){
 if(word&&!norm([r.name,r.id,r.subtitle,r.i,r.variant].join(" ")).includes(norm(word.trim())))return false;
 switch(filter){
 case "bars":return Object.keys(r.frames).length;
 case "held":return r.id.startsWith("held_");
 case "slots":return r.slots.some(s=>s[3]);
 case "image":return r.same<1024;
 case "different":return r.changed;
 case "pose":return r.poses.length;
 case "big":return r.big>32;
 case "exact":return !r.changed&&r.same===1024;
 case "armor":return r.group.startsWith("armor_not_printed");
 case "hands":case "equipment":case "effects":return r.section===filter;
 default:return true;
 }
}
function setHash(){
 const q = new URLSearchParams({tab,id:current,port:loader});
 if(pct!=="")q.set("fill",pct);
 if(stacked)q.set("overlay","1");
 if(advanced)q.set("advanced","1");
 if(displaySlots)q.set("slots","1");
 try{history.replaceState(null,"","#"+q.toString())}catch{}
}
function renderMenu(){
 $("#tabs").innerHTML=Object.entries(nav).map(([k,t])=>button("","tab-"+k,t,k===tab)).join("");
 $("#ports").querySelectorAll("button").forEach(b=>b.setAttribute("aria-pressed",String(b.dataset.port===loader)));
 $("#listTitle").textContent=tab==="line"?"Этапы":nav[tab];
 $("#filter").innerHTML=Object.entries(filters[tab]).map(([k,v])=>'<option value="'+k+'">'+v+'</option>').join("");
 $("#filter").value=filter;
 $("#filter").hidden=$("#q").parentElement.hidden=tab==="line";
 $("#q").value=word;
 list=records();
 renderList(true);
}
function renderList(scroll){
 subset=list.filter(matches);
 if(filter==="changed")subset.sort((a,b)=>b.big-a.big);
 if(!subset.some(v=>v.i===current)&&subset.length){current=subset[0].i;pct="";chosen=null;}
 $("#count").textContent=subset.length+" / "+list.length;
 $("#mini").innerHTML=subset.map(r=>'<option value="'+r.i+'">'+esc(r.name+(r.variant?" · "+r.subtitle:""))+'</option>').join("");
 $("#mini").disabled=!subset.length;
 $("#list").innerHTML=subset.map(r=>'<button class="pick" data-record="'+r.i+'">'+(tab==="items"?sprite(r.i,.875):'<span class="num">'+String(r.i+1).padStart(2,"0")+'</span>')+
  '<span class="txt">'+esc(r.name)+'<small>'+esc(r.subtitle)+'</small></span>'+(r.changed?'<i title="Различия в обычной подсказке" class="dot"></i>':'')+'</button>').join("");
 if(!scroll)$("#list").scrollTop=0;
 select(current,scroll);
}
function select(i,scroll=true){
 if(i!==current){chosen=null;pct="";}
 current=i;
 const idx=subset.findIndex(r=>r.i===i);
 $("#prev").disabled=idx<=0;
 $("#next").disabled=idx<0||idx===subset.length-1;
 $("#mini").value=String(i);
 const old=$("#list [aria-current=true]");
 if(old)old.removeAttribute("aria-current");
 const active=$("#list [data-record='"+i+"']");
 if(active){
  active.setAttribute("aria-current","true");
  if(scroll)active.scrollIntoView({block:"nearest"});
 }
 $("#main").scrollTop=0;
 if(idx<0){
  $("#sub").textContent="";
  $("#title").textContent="Ничего не найдено";
  $("#view").innerHTML=button("","reset","Показать весь список");
  $("#sources").innerHTML="";
  return;
 }
 setHash();
 const r=list[i];
 $("#title").textContent=r.name;
 $("#sub").textContent=tab==="line"?"ГЕНЕРАТОР  /  BATBOX  /  ДРОБИТЕЛЬ":(tab==="items"?"#"+i+"   ·   ":"")+r.id+(r.variant?"   ·   "+r.variant:"");
 const sources=[];
 const add=(path,label)=>sources.push(link(path,label));
 if(tab==="panels")panel(r,add);
 if(tab==="items")item(r,add);
 if(tab==="scenes")scene(r,add);
 if(tab==="line")line(r,add);
 add("verification.md","Протокол");
 add("../SHA256SUMS","Контрольные суммы");
 $("#sources").innerHTML=sources.join("")+'<code class="wide">'+portName[loader]+' · SHA-256 &nbsp; '+port().sha+'</code>';
}
function panel(r,add){
 const w=r.dims[0],h=r.dims[1];
 const bars=Object.keys(r.frames).sort((a,b)=>+a-+b);
 if(!bars.includes(pct))pct="";
 const sample=pct!==""?r.frames[pct]:null;
 const active=r.slots.filter(s=>s[3]===1&&s[1]>=0&&s[2]>=0&&s[1]+16<=w&&s[2]+16<=h);
 const media=sample?"/gauges/"+r.id+"-gauge-"+pct+".png":"/survey/"+r.id+".png";
 const ref="reference"+media, live=loader+media;
 const controls=group(button("","adjacent","Рядом",!stacked)+button("","overlay","Наложение",stacked))+
  (active.length&& !sample?group(button("","hitboxes","Слоты · "+active.length,displaySlots)):"");
 const series=bars.length?'<div class="row">'+group(button("","fill-","Открытие",!sample)+bars.map(p=>button("","fill-"+p,p+"%",p===pct)).join(""))+'</div>':"";
 const angle=stacked?1.5:1;
 const holder='style="width:'+w*2*angle+'px;aspect-ratio:'+w+'/'+h+'"';
 function picture(path,dims,markers){
  const x=Math.floor((dims[0]/2-w)/2)*2,y=Math.floor((dims[1]/2-h)/2)*2;
  const rects=markers&&displaySlots&&!sample?active.map(s=>'<button aria-label="Слот '+s[0]+'" title="Слот '+s[0]+'" class="box" aria-pressed="'+(s[0]===chosen)+'" data-act="slot-'+s[0]+'" style="left:'+(s[1]/w*100)+'%;top:'+(s[2]/h*100)+'%;width:'+(1600/w)+'%;height:'+(1600/h)+'%"></button>').join(""):"";
  return '<img alt="" src="'+path+'" style="width:'+dims[0]/(2*w)*100+'%;left:'+(-x/(2*w)*100)+'%;top:'+(-y/(2*h)*100)+'%">'+rects;
 }
 function shot(path,dims,title,c){
  return '<div class="frame '+c+'">'+cap(title,path)+'<div class="stage"><div class="crop" '+holder+'>'+picture(path,dims,true)+'</div></div></div>';
 }
 let shots;
 if(stacked){
  shots='<div class="frame"><div class="cap">'+link(ref,"1.12.2")+link(live,portName[loader]+" 26.4")+'</div><div class="stage"><div class="crop" '+holder+'>'+
   '<div>'+picture(live,r.after,true)+'</div><div class="mask" style="pointer-events:none;clip-path:inset(0 '+(100-frame)+'% 0 0)">'+picture(ref,r.before,false)+'</div>'+
   '<span class="splitter" style="left:'+frame+'%"></span></div></div><label class="grip">1.12.2<input id="cut" type="range" min="0" max="100" value="'+frame+'" aria-label="Граница между двумя версиями">26.4</label></div>';
 }else shots='<div class="pair">'+shot(ref,r.before,"IC² · 1.12.2","")+shot(live,r.after,portName[loader]+" · 26.4","current")+'</div>';
 const exact=sample?sample.reduce((v,a)=>v+a[2],0):r.same;
 const total=sample?sample.reduce((v,a)=>v+a[1],0):r.samples;
 const big=sample?sample.reduce((v,a)=>v+a[3],0):r.big;
 const metrics=metric(r.dims.join(" × "),"Размер в GUI")+metric(r.cells,"Видимых слотов")+metric(r.matched?"Совпадают":"Различаются","Координаты и порядок",r.matched?"ok":"diff")+metric(ratio(exact,total),sample?"Совпало на индикаторах":"Совпало на всей панели");
 let info=sample?'<div class="section"><h2>Заполнение · '+pct+'%</h2></div><div class="tablewrap"><table><thead><tr><th>Область</th><th>Площадь 1.12.2, пикс.</th><th>Площадь 26.4, пикс.</th><th>Расхождения границ</th></tr></thead><tbody>'+
  sample.map(([name,size,same,big,was,now,diff])=>'<tr><td>'+esc(gauges[name]||name.replace(/^row(\d+)$/,(_,x)=>"Ряд "+(+x+1)))+'</td><td>'+n(was)+'</td><td>'+n(now)+'</td><td class="'+(diff?"diff":"ok")+'">'+n(diff)+'</td></tr>').join("")+'</tbody></table></div>':"";
 if(displaySlots&&active.length&&!sample){
  const s=active.find(x=>x[0]===chosen)||active[0];
  chosen=s[0];
  const ids=D.sets[s[6]];
  info='<div class="section"><h2>Слот '+s[0]+' · '+s[1]+', '+s[2]+'</h2><select id="chooseSlot" aria-label="Номер слота">'+active.map(a=>'<option value="'+a[0]+'" '+(s===a?"selected":"")+'>Слот '+a[0]+' · '+a[1]+', '+a[2]+'</option>').join("")+'</select></div>'+
   '<p class="caption">Лимит '+s[5]+' · '+(s[4]?"Можно забрать":"Забирать нельзя")+' · Принимает '+ids.length+' из 628 образцов</p>'+
   (ids.length?'<div class="slotlist">'+ids.map(i=>'<button class="tag" data-act="item-'+i+'">'+sprite(i,.75)+esc(port().items[i].tips[0][0])+(port().items[i].variant?" · "+esc(itemVariant(port().items[i].variant)):"")+'</button>').join("")+'</div>':'<p class="note">Вручную поместить один из проверенных образцов в этот слот не удалось.</p>');
 }
 let note="Цвет сравнивается с учётом шрифта, подсветки и предметов. ";
 if(sample)note="В этом режиме сравниваются только прямоугольники индикаторов. Значения в таблице показывают площадь заполнения в пикселях. ";
 if(r.id==="chunk_loader")note+="На карте этого окна виден разный ландшафт двух тестовых миров. ";
 if(r.id.endsWith("_transformer"))note+="Кнопки трансформатора отрисовывает сама игра. ";
 if(r.id==="nuclear_reactor"&&!sample)note+="При первом открытии без камер доступны три столбца. ";
 $("#view").innerHTML='<div class="meta">'+metrics+'</div>'+series+'<div class="row">'+controls+'</div>'+shots+info+
  '<p class="note">'+note+'<b>'+n(exact)+' из '+n(total)+'</b> пикселей совпали полностью. У '+n(big)+' разница хотя бы по одному каналу RGB больше 32.</p>';
 if(displaySlots&&chosen!=null)document.querySelectorAll(".crop .box").forEach(b=>b.setAttribute("aria-pressed",String(b.dataset.act==="slot-"+chosen)));
 add(loader+"/survey/pixels.tsv","Пиксели");
 add(loader+"/survey/comparison.tsv","Геометрия");
 add(loader+"/rules/slot-rules.tsv","Проверки слотов");
 if(bars.length)add(loader+"/gauges/gauges.tsv","Индикаторы");
}
function item(r,add){
 const i=r.i, before=D.catalog[i][+advanced],after=r.tips[+advanced];
 const metrics=metric(n(r.same)+" / 1 024","Совпало пикселей",r.same===1024?"ok":"")+metric(n(r.big),"Разница RGB больше 32")+metric((4-r.poses.length)+" / 4","Положение в руке",r.poses.length?"diff":"ok")+metric(same(before,after)?"Совпадает":"Различается","Полный текст",same(before,after)?"ok":"diff");
 function sample(platform,title,labels,other){
  const path=platform+"/icons/icons-"+Math.floor(i/240)+".png";
  return '<div class="frame '+(platform===loader?"current":"")+'">'+cap(title,path)+'<div class="stage">'+sprite(i,5,platform,false)+'</div><div class="hover">'+labels.map((t,k)=>'<div class="'+(t&&!other.includes(t)?"change":"")+'">'+(k===0?"<b>"+esc(t)+"</b>":esc(t)||"&nbsp;")+'</div>').join("")+'</div></div>';
 }
 let info=[];
 if(r.group.startsWith("armor_not_printed"))info.push("В 26.4 отсутствуют строки брони и твёрдости у этой экипировки. Защита специальной брони рассчитывается отдельно от этих надписей.");
 if(attrLabel[r.group])info.push(attrLabel[r.group]);
 if(r.id==="ic2:rubber_leaves")info.push("Гевея использует текстуру берёзовой листвы Minecraft. Между версиями рисунок берёзы изменился.");
 if(r.poses.length)info.push("Преобразование ванильной модели меди отличается в левой руке при виде от третьего лица.");
 if(advanced)info.push("Изменены системные данные F3+H. У старого клиента есть числовые идентификаторы и метаданные предметов.");
 $("#view").innerHTML='<div class="meta">'+metrics+'</div><div class="row">'+group(button("","normal","Обычная",!advanced)+button("","advanced","Расширенная · F3+H",advanced))+
 '<div class="tiny">'+esc(itemVariant(r.variant)||"Базовый вариант")+'</div></div><div class="pair">'+sample("reference","IC² · 1.12.2",before,after)+sample(loader,portName[loader]+" · 26.4",after,before)+'</div>'+
 '<p class="note">'+esc(info.join(" "))+'</p><p class="note">Значок снят с экрана в области 32 × 32 пикселя и увеличен в пять раз. Подсказки показаны без цветовых кодов. Оранжевым выделены строки, которых нет в соседнем тексте. При подсчёте учитывается и порядок строк.</p>';
 add(loader+"/icons/icons.tsv","Все значки");
 add(loader+"/icons/tooltip-diff.tsv","Тексты");
 add(loader+"/icons/hand-diff.tsv","Положения в руке");
 if(r.group)add("attributes/attributes.tsv","Атрибуты");
}
function scene(r,add){
 function render(name,title){
  const url=name+"/"+r.section+"/"+r.file;
  return '<section class="frame '+(name===loader?'current':'')+'">'+cap(title,url)+'<a href="'+url+'" target="_blank" rel="noopener"><img class="full" alt="'+esc(r.name)+'" src="'+url+'"></a></section>';
 }
 const two=r.section!=="effects";
 $("#view").innerHTML='<div class="'+(two?"pair":"")+'">'+(two?render("reference","IC² · 1.12.2"):"")+render(loader,portName[loader]+" · 26.4")+'</div><p class="note">'+(two?
  "Снимки приведены целиком. Разрешения, ракурсы, окружение и масштаб видимой области могут отличаться. Откройте снимок, чтобы рассмотреть его в исходном размере.":
  "Кадр 26.4 из проверки звуковых событий, освещения и частиц. Клиент работал с нулевой громкостью. В журнале зафиксированы запросы на воспроизведение звуков.")+'</p>';
 add(loader+"/"+r.section+"/client.log","Журнал клиента");
 if(r.section==="hands")add(loader+"/hands/toolboxes.tsv","Крышки ящиков");
 if(r.section==="equipment")add(loader+"/equipment/measurements.tsv","Измерения экипировки");
 if(!two)add("assets-"+loader+".log","Анимации и звук");
}
const buckets=[
 ["Генератор","#ffca65",r=>r[3]],
 ["BatBox","#62cfb1",r=>r[4]],
 ["Дробитель","#6eb3f5",r=>r[5]],
 ["Аккумулятор","#b59cff",r=>r[6]],
 ["Топливо","#60707e",r=>10*r[7]],
 ["Израсходовано","#f79067",r=>r[11]]
];
function chart(rows,selected){
 const W=880,H=240,x=i=>Math.round(i*W/(rows.length-1)*100)/100;
 const yy=a=>+(H-a*H/4000).toFixed(2);
 let totals=rows.map(()=>0);
 let shapes="";
 for(const [key,color,value] of buckets){
  const top=rows.map((r,i)=>totals[i]+value(r));
  const ab=top.map((v,i)=>x(i)+","+yy(v));
  const ba=totals.map((v,i)=>x(i)+","+yy(v)).reverse();
  shapes+='<polygon fill="'+color+'" opacity=".9" points="'+ab.join(" ")+" "+ba.join(" ")+'"><title>'+key+'</title></polygon>';
  totals=top;
 }
 for(let i=1;i<rows.length;i++)if(rows[i][0]!==rows[i-1][0])shapes+='<path d="M'+x(i)+' 0v240" stroke="#161a1f" stroke-dasharray="6 5" stroke-width="2"/>';
 return '<svg viewBox="0 0 880 240" class="trace" role="img" aria-label="Баланс энергии от 0 до 4 000 EU на каждом из 540 тактов">'+shapes+
  '<path id="pointer" d="M0 -3v246" stroke="white" stroke-width="3" transform="translate('+x(selected)+' 0)"/></svg>';
}
function readTick(i){
 const row=port().ticks[i];
 $("#pointer").setAttribute("transform","translate("+(i*880/(port().ticks.length-1))+" 0)");
 $("#tick").textContent=n(i+1)+" / "+port().ticks.length;
 $("#cycle").textContent="Этап "+(row[0]+1)+" · такт мира "+row[2]+" · обработка "+row[8]+" / 300";
 $("#balances").innerHTML=buckets.map(([k,c,f])=>'<span style="--col:'+c+'">'+k+'<strong>'+n(f(row))+' EU</strong></span>').join("");
 $("#sum").textContent=n(buckets.reduce((a,b)=>a+b[2](row),0))+" EU";
}
function line(r,add){
 const a=port().ticks;
 const idx=a.reduce((old,x,i)=>Math.abs(x[2]-r.tick)<Math.abs(a[old][2]-r.tick)?i:old,0);
 const value=metric(n(r.batbox_eu)+" EU","BatBox в контрольной точке")+metric(n(r.mill_eu)+" EU","Дробитель")+
  metric(n(r.battery_eu)+" EU","Аккумулятор")+metric(r.crushed_in_player,"Дроблёная медь у игрока");
 $("#view").innerHTML='<div class="meta">'+value+'</div><p class="note"><b>'+notes[r.id]+'</b> Время контрольной точки в мире '+r.tick+'.</p>'+
  '<div class="plot"><div class="row"><h2>Энергия одного угля</h2><strong id="sum" class="ok"></strong></div>'+
  chart(a,idx)+'<input id="scrub" type="range" min="0" max="'+(a.length-1)+'" value="'+idx+'" aria-label="Номер наблюдения">'+
  '<div class="group"><span id="tick" class="mono"></span><span id="cycle" class="caption"></span></div><div class="legend" id="balances"></div></div>'+
  '<p class="note">Проведите ползунком по 540 наблюдениям на сервере. Отмечены три перезапуска. Ползунок сначала указывает на ближайший к выбранной точке замер. У топлива показан оставшийся запас выработки из расчёта 10 EU за такт. Перемещение игрока, плавка и сбор смолы ускорены. Линия работает на штатных тактах.</p>';
 readTick(idx);
 add("fresh/"+loader+"-fresh-ticks.tsv","540 замеров");
 add("fresh/"+loader+"-fresh-line.tsv","Сохранения и выдача");
}
function changeTab(t,i=0){
 tab=t;current=i;word="";filter="all";chosen=null;pct="";
 renderMenu();
}
function move(step){
 const idx=subset.findIndex(v=>v.i===current);
 if(idx>=0&&subset[idx+step])select(subset[idx+step].i);
}
function action(k){
 if(k.startsWith("tab-"))return changeTab(k.slice(4));
 if(k.startsWith("item-"))return changeTab("items",Number(k.slice(5)));
 if(k==="reset")return changeTab(tab);
 if(k==="overlay"||k==="adjacent")stacked=k==="overlay";
 if(k==="normal"||k==="advanced")advanced=k==="advanced";
 if(k==="hitboxes")displaySlots=!displaySlots;
 if(k.startsWith("fill-"))pct=k.slice(5);
 if(k.startsWith("slot-"))chosen=Number(k.slice(5));
 const pos=$("#main").scrollTop;
 select(current,false);
 $("#main").scrollTop=pos;
}
document.addEventListener("click",e=>{
 const b=e.target.closest("button");
 if(!b||b.disabled)return;
 if(b.dataset.port){loader=b.dataset.port;return renderMenu();}
 if(b.dataset.record)return select(+b.dataset.record,false);
 if(b.dataset.act)return action(b.dataset.act);
 if(b.id==="prev"||b.id==="next")move(b.id==="next"?1:-1);
});
document.addEventListener("keydown",e=>{
 if(e.altKey||e.metaKey||e.ctrlKey||e.shiftKey||e.target.matches("input,select,textarea"))return;
 if(e.key==="ArrowLeft"||e.key==="ArrowRight")move(e.key==="ArrowRight"?1:-1);
 if(e.key==="/"&&tab!=="line"){e.preventDefault();$("#q").focus();}
});
document.addEventListener("input",e=>{
 const input=e.target;
 if(input.id==="scrub")readTick(+input.value);
 if(input.id==="cut"){
  frame=+input.value;
  $(".splitter").style.left=frame+"%";
  $(".mask").style.clipPath="inset(0 "+(100-frame)+"% 0 0)";
 }
 if(input.id==="q"){word=input.value;renderList(false);}
});
$("#filter").onchange=e=>{filter=e.target.value;renderList(false);};
$("#mini").onchange=e=>select(+e.target.value);
document.addEventListener("change",e=>{if(e.target.id==="chooseSlot")action("slot-"+e.target.value);});
function init(){
 const params=new URLSearchParams(location.hash.slice(1));
 if(Object.hasOwn(nav,params.get("tab")))tab=params.get("tab");
 if(Object.hasOwn(portName,params.get("port")))loader=params.get("port");
 current=Number(params.get("id"))||0;
 pct=params.get("fill")||"";
 stacked=params.get("overlay")==="1";
 advanced=params.get("advanced")==="1";
 displaySlots=params.get("slots")==="1";
 $("#build").textContent=D.version;
 renderMenu();
}
init();
