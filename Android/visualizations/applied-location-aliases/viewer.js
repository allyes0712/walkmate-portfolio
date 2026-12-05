(() => {
  "use strict";
  const data = JSON.parse(document.getElementById("alias-data").textContent);
  const basemap = JSON.parse(document.getElementById("basemap-data").textContent);
  const el = id => document.getElementById(id);
  const {histories, cells, aliases, meta} = data;
  const collator = new Intl.Collator("ko");
  const number = value => value.toLocaleString("ko-KR");
  const normalize = value => value.normalize("NFKC").toLocaleLowerCase("ko-KR").replace(/^대한민국\s*/, "").replace(/[^0-9a-z가-힣]/g, "");
  const roleLabel = {SLOW:"SLOW · 경로",FAST_DEPARTURE:"FAST · 출발",FAST_ARRIVAL:"FAST · 도착"};
  const aliasCells = aliases.map(() => new Set());
  const cellHistories = cells.map(() => new Set());
  cells.forEach((cell, index) => cell.aliases.forEach(([alias]) => aliasCells[alias].add(index)));
  histories.forEach((history, index) => history.cells.forEach(([cell]) => cellHistories[cell].add(index)));
  const aliasHistories = aliases.map((_, index) => new Set([...aliasCells[index]].flatMap(cell => [...cellHistories[cell]])));
  const occupiedRegions = new Map();
  const region = (x,y) => `${Math.floor(x*10)},${Math.floor(y*10)}`;
  cells.forEach(cell => { const key = region(cell.longitude,cell.latitude); occupiedRegions.set(key,(occupiedRegions.get(key)||0)+1); });
  const mainRegion = [...occupiedRegions].sort((a,b) => b[1]-a[1])[0]?.[0];
  const initial = histories.find(history => history.cells.length && history.route.length &&
    region(history.longitude,history.latitude) === mainRegion &&
    d3.max(history.route, p=>p[0])-d3.min(history.route,p=>p[0]) < .018 &&
    d3.max(history.route, p=>p[1])-d3.min(history.route,p=>p[1]) < .012) || histories.find(history=>history.cells.length);
  const state = {history:initial?.id || "",query:"",type:"",cell:null,alias:null,limit:50};
  let scope, projection, geoPath, width=0, height=0, transform=d3.zoomIdentity, scheduledFrame;
  const svg=d3.select(el("map"));
  const mapGroup=svg.append("g");
  const background=mapGroup.append("g").attr("aria-hidden","true");
  const routes=mapGroup.append("g");
  const grid=mapGroup.append("g");
  const dots=svg.append("g").attr("aria-hidden","true");
  const labels=svg.append("g").attr("aria-hidden","true");
  const endpoints=svg.append("g").attr("aria-hidden","true");
  const roadFeatures=basemap.features.filter(f=>f.geometry.type==="LineString");
  const places=basemap.features.filter(f=>f.geometry.type==="Point");
  const groupedRoads=d3.groups(roadFeatures, f=>{
    const kind=f.properties.kind;
    return ["coastline","waterway"].includes(kind)?"water":
      ["motorway","trunk","primary","secondary","tertiary"].includes(kind)?"major":
      ["footway","path","steps"].includes(kind)?"path":"minor";
  }).map(([kind,features])=>({kind,geometry:{type:"MultiLineString",coordinates:features.map(f=>f.geometry.coordinates)}}));
  const gridPolygons=cells.map(cell=>{
    const [x,y]=cell.cellId.split(":").map(Number);
    const coord=(dx,dy)=>[(x+dx)*meta.gridMeters/(meta.earthRadiusMeters*Math.cos(meta.gridReferenceLatitude*Math.PI/180))*180/Math.PI,
      (y+dy)*meta.gridMeters/meta.earthRadiusMeters*180/Math.PI];
    // Clockwise geographic ring for d3-geo's small polygon convention.
    return {type:"Polygon",coordinates:[[coord(0,0),coord(0,1),coord(1,1),coord(1,0),coord(0,0)]]};
  });
  const zoom=d3.zoom().scaleExtent([.2,80]).on("zoom",event=>{
    transform=event.transform;
    mapGroup.attr("transform",transform);
    if(scheduledFrame) cancelAnimationFrame(scheduledFrame);
    scheduledFrame=requestAnimationFrame(drawAnnotations);
    el("tooltip").hidden=true;
  });
  svg.call(zoom).on("dblclick.zoom",null);

  function add(parent,tag,text,className){
    const node=document.createElement(tag);
    if(text!==undefined) node.textContent=text;
    if(className) node.className=className;
    parent.append(node);
    return node;
  }
  function option(select,value,text){const o=add(select,"option",text);o.value=value;}
  option(el("history-select"),"",`전체 기록 · ${histories.length}개`);
  histories.forEach(history=>option(el("history-select"),history.id,`${history.dateText.slice(5,16)} · ${history.locationAddress||"주소 없음"}`));
  [...new Set(aliases.map(alias=>alias.aliasType))].sort().forEach(type=>option(el("type-select"),type,type));
  el("history-select").value=state.history;
  el("snapshot").textContent=`${meta.snapshotAt.replace("T"," ").replace("+09:00"," KST")} · 기록 ${number(meta.historyCount)}개 / 셀 ${number(meta.cellCount)}개 / alias ${number(meta.aliasCount)}개 / 셀–alias 연결 ${number(meta.cellAliasCount)}개`;

  function computeScope(){
    const baseHistories=histories.filter(h=>!state.history||h.id===state.history);
    const baseCells=new Set(baseHistories.flatMap(h=>h.cells.map(link=>link[0])));
    const ranks=new Map();
    baseCells.forEach(index=>cells[index].aliases.forEach(([alias,rank])=>ranks.set(alias,Math.min(ranks.get(alias)??Infinity,rank))));
    const query=state.query.trim().toLowerCase(), normalized=normalize(query);
    const matches=index=>{
      const alias=aliases[index];
      return (!state.type||alias.aliasType===state.type)&&(!query||alias.displayText.toLowerCase().includes(query)||(normalized&&alias.normalizedText.includes(normalized)));
    };
    const matchedAliases=new Set([...ranks.keys()].filter(matches));
    const filtered=!!query||!!state.type;
    const matchedCells=new Set([...baseCells].filter(index=>cells[index].aliases.some(([alias])=>matchedAliases.has(alias))));
    const visibleHistories=filtered?baseHistories.filter(h=>h.cells.some(([cell])=>matchedCells.has(cell))):baseHistories;
    const highlighted=state.alias!==null?new Set([...aliasCells[state.alias]].filter(index=>baseCells.has(index))):filtered?matchedCells:new Set();
    let list=[...matchedAliases];
    if(state.cell!==null) list=list.filter(index=>aliasCells[index].has(state.cell));
    list.sort((a,b)=>(ranks.get(a)-ranks.get(b))||collator.compare(aliases[a].displayText,aliases[b].displayText)||collator.compare(aliases[a].aliasType,aliases[b].aliasType));
    const roles=new Map();
    baseHistories.forEach(h=>h.cells.forEach(([index,role])=>{if(!roles.has(index))roles.set(index,new Set());roles.get(index).add(role);}));
    return {baseHistories,baseCells,matchedCells,matchedAliases,highlighted,visibleHistories,list,ranks,roles,filtered};
  }
  const fast=index=>!scope.roles.get(index)?.has("SLOW");
  const cellName=index=>[...cells[index].aliases].sort((a,b)=>a[1]-b[1]).map(([alias])=>aliases[alias].displayText)[0]||"연결된 alias 없음";
  function resetSelection(){state.cell=null;state.alias=null;state.limit=50;}
  function selectCell(index){state.cell=state.cell===index?null:index;state.alias=null;state.limit=50;render(false);}
  function selectAlias(index){state.alias=state.alias===index?null:index;render(true);}
  function selectHistory(id){state.history=id;el("history-select").value=id;resetSelection();render(true);}

  function render(fit){
    scope=computeScope();
    const shownCells=scope.filtered?scope.matchedCells.size:scope.baseCells.size;
    el("result-summary").textContent=`${state.history?"선택한 기록":"전체 기록"} → ${number(scope.visibleHistories.length)}개 기록 · ${number(shownCells)}개 셀 · ${number(scope.matchedAliases.size)}개 alias${state.query?` / 검색: ${state.query}`:""}`;
    renderDetails();renderList();renderHistory();
    drawMap(fit);
  }
  function renderDetails(){
    const container=el("selection");container.replaceChildren();
    if(state.cell===null&&state.alias===null)return;
    if(state.alias!==null){
      const alias=aliases[state.alias];
      add(container,"h2",alias.displayText);
      add(container,"p",`${alias.aliasType} · ${alias.source}`,"secondary");
      add(container,"p",`현재 범위 ${scope.highlighted.size}개 셀 · 전체 ${aliasHistories[state.alias].size}개 기록에 연결`);
      add(container,"div",`aliasId: ${alias.aliasId}`,"mono");
      add(container,"div",`normalized: ${alias.normalizedText}`,"mono");
    }else{
      const cell=cells[state.cell];
      add(container,"h2","선택한 주소 조회 셀");
      add(container,"p",cellName(state.cell));
      add(container,"div",`${cell.cellId} · ${cell.geocodeStatus}`,"mono");
      add(container,"div",`${cell.latitude.toFixed(6)}, ${cell.longitude.toFixed(6)}`,"mono");
      add(container,"p",[...scope.roles.get(state.cell)||[]].map(role=>roleLabel[role]||role).join(" / "),"secondary");
      add(container,"p",`저장 alias ${cell.aliases.length}개 · 연결 기록 ${cellHistories[state.cell].size}개`);
      if(cell.lastError)add(container,"p",cell.lastError,"secondary");
    }
    const actions=add(container,"div",undefined,"selection-actions");
    const clear=add(actions,"button","선택 해제");clear.onclick=()=>{resetSelection();render(false);};
    if(state.alias!==null){const fit=add(actions,"button","일치 셀 보기");fit.onclick=()=>drawMap(true);}
  }
  function renderList(){
    el("list-title").textContent=state.cell!==null?"이 셀에 저장된 alias":"연결된 alias";
    el("list-count").textContent=`${number(scope.list.length)}개`;
    const container=el("alias-list");container.replaceChildren();
    if(!scope.list.length)add(container,"p","조건에 맞는 alias가 없습니다.","empty");
    scope.list.slice(0,state.limit).forEach(index=>{
      const alias=aliases[index];
      const button=add(container,"button",undefined,"alias-row"+(state.alias===index?" active":""));
      button.type="button";button.dataset.aliasId=alias.aliasId;button.setAttribute("aria-pressed",String(state.alias===index));
      add(button,"span",alias.displayText,"alias-name");
      const linkedCells=[...aliasCells[index]].filter(cell=>scope.baseCells.has(cell)).length;
      const rank=state.cell===null?scope.ranks.get(index):cells[state.cell].aliases.find(link=>link[0]===index)?.[1];
      add(button,"span",`${alias.aliasType} · ${linkedCells}개 셀 · 원본 rank ${rank}`,"alias-meta");
      button.onclick=()=>selectAlias(index);
    });
    el("show-more").hidden=scope.list.length<=state.limit;
    el("show-more").textContent=`50개 더 보기 (${number(Math.min(state.limit,scope.list.length))} / ${number(scope.list.length)})`;
  }
  function renderHistory(){
    const container=el("history-info");container.replaceChildren();
    let historyList=scope.visibleHistories;
    if(state.alias!==null)historyList=historyList.filter(h=>h.cells.some(([cell])=>aliasCells[state.alias].has(cell)));
    else if(state.cell!==null)historyList=historyList.filter(h=>h.cells.some(([cell])=>cell===state.cell));
    el("history-detail").querySelector("summary").textContent=`${state.history?"선택한 기록 상세":"연결된 기록"} · ${historyList.length}개`;
    historyList.forEach(history=>{
      const button=add(container,"button",undefined,"history-row");
      add(button,"span",`${history.dateText} · ${history.locationAddress||"주소 없음"}`);
      add(button,"span",`${((history.walkDistanceMeters||0)/1000).toFixed(2)} km / ${Math.round((history.walkDurationSeconds||0)/60)}분 · 경로점 ${number(history.route.length)}개 · 셀 ${new Set(history.cells.map(link=>link[0])).size}개`,"secondary");
      add(button,"span",history.id,"mono");
      button.onclick=()=>selectHistory(history.id);
    });
  }
  function fitPoints(){
    if(state.alias!==null&&scope.highlighted.size)return [...scope.highlighted].map(i=>[cells[i].longitude,cells[i].latitude]);
    if(scope.filtered&&scope.matchedCells.size)return [...scope.matchedCells].map(i=>[cells[i].longitude,cells[i].latitude]);
    let points=scope.baseHistories.flatMap(history=>history.route);
    if(!points.length)points=[...scope.baseCells].map(i=>[cells[i].longitude,cells[i].latitude]);
    return points;
  }
  function drawMap(fit){
    const box=el("map").getBoundingClientRect();
    const resized=width!==box.width||height!==box.height;
    width=box.width;height=box.height;
    svg.attr("viewBox",`0 0 ${width} ${height}`);
    if(fit||resized||!projection){
      const points=fitPoints();
      if(!points.length){return;}
      const [minX,maxX]=d3.extent(points,p=>p[0]),[minY,maxY]=d3.extent(points,p=>p[1]);
      // Give even a single cell geographic padding so fitExtent never has a zero span.
      const padded={type:"MultiPoint",coordinates:[[minX-.00055,minY-.0004],[maxX+.00055,maxY+.0004]]};
      projection=d3.geoMercator().fitExtent([[35,width<500?85:45],[width-35,height-45]],padded);
      geoPath=d3.geoPath(projection);
      transform=d3.zoomIdentity;
      svg.call(zoom.transform,d3.zoomIdentity);
    }
    background.selectAll("path").data(groupedRoads).join("path")
      .attr("class",d=>`background-road ${d.kind}`).attr("d",d=>geoPath(d.geometry));
    const matchedHistoryIds=new Set(scope.visibleHistories.map(h=>h.id));
    routes.selectAll("path").data(scope.baseHistories.filter(h=>h.route.length>1),h=>h.id).join("path")
      .attr("class",h=>`history-line${scope.filtered&&!matchedHistoryIds.has(h.id)?" dim":""}`)
      .attr("d",h=>geoPath({type:"LineString",coordinates:h.route}));
    grid.selectAll("path").data([...scope.baseCells],i=>i).join("path")
      .attr("class",i=>`cell${fast(i)?" fast":""}${scope.highlighted.has(i)?" matched":""}${(scope.filtered||state.alias!==null)&&!scope.highlighted.has(i)?" dim":""}${state.cell===i?" selected":""}`)
      .attr("data-cell-index",i=>i).attr("d",i=>geoPath(gridPolygons[i]));
    mapGroup.attr("transform",transform);
    drawAnnotations();
  }
  function screen(point){return transform.apply(projection(point));}
  function drawAnnotations(){
    if(!projection||!scope)return;
    const centerPoints=[...scope.baseCells].map(index=>({index,xy:screen([cells[index].longitude,cells[index].latitude])}));
    const size=Math.max(3,Math.min(7,3.5*Math.sqrt(transform.k)));
    dots.selectAll("circle").data(centerPoints.filter(p=>p.xy[0]>0&&p.xy[0]<width&&p.xy[1]>0&&p.xy[1]<height),p=>p.index).join("circle")
      .attr("class",p=>`cell-center${fast(p.index)?" fast":""}${scope.highlighted.has(p.index)?" matched":""}`)
      .attr("cx",p=>p.xy[0]).attr("cy",p=>p.xy[1]).attr("r",size)
      .attr("opacity",p=>(scope.filtered||state.alias!==null)&&!scope.highlighted.has(p.index)?.18:1);
    const endpointData=scope.visibleHistories.filter(h=>h.route.length).flatMap(h=>[
      {kind:"start",point:h.route[0]}, {kind:"end",point:h.route[h.route.length-1]}
    ]).map(p=>({...p,xy:screen(p.point)}));
    endpoints.selectAll("path").data(endpointData).join("path").attr("class",p=>`endpoint ${p.kind}`)
      .attr("transform",p=>`translate(${p.xy[0]},${p.xy[1]})`)
      .attr("d",d3.symbol().type(p=>p.kind==="start"?d3.symbolCircle:d3.symbolSquare).size(115));
    // Keep map labels screen-sized and avoid overlaps; all names come from OSM or Room.
    const candidates=[];
    if(state.cell!==null)candidates.push({text:cellName(state.cell),point:[cells[state.cell].longitude,cells[state.cell].latitude],selected:true});
    places.forEach(f=>candidates.push({text:f.properties.name,point:f.geometry.coordinates}));
    // Street names aid orientation when the selected walk is smaller than a neighbourhood.
    roadFeatures.filter(f=>f.properties.name).forEach(f=>candidates.push({text:f.properties.name,point:f.geometry.coordinates[Math.floor(f.geometry.coordinates.length/2)]}));
    const accepted=[],boxes=[],names=new Set();
    for(const candidate of candidates){
      if(names.has(candidate.text))continue;
      const [x,y]=screen(candidate.point),labelWidth=Math.min(250,candidate.text.length*10+12);
      if(x<12||x+labelWidth>width-10||y<55||y>height-35)continue;
      const box=[x-5,y-18,x+labelWidth,y+6];
      if(boxes.some(b=>box[0]<b[2]+10&&box[2]>b[0]-10&&box[1]<b[3]+12&&box[3]>b[1]-12))continue;
      accepted.push({...candidate,x,y});boxes.push(box);names.add(candidate.text);
      if(accepted.length>=18)break;
    }
    labels.selectAll("text").data(accepted,d=>d.text).join("text").attr("class",d=>d.selected?"cell-label":"map-label")
      .attr("x",d=>d.x+6).attr("y",d=>d.y-7).text(d=>d.text.length>25?d.text.slice(0,24)+"…":d.text);
    const a=projection.invert(transform.invert([20,height/2])),b=projection.invert(transform.invert([120,height/2]));
    const meters=d3.geoDistance(a,b)*meta.earthRadiusMeters;
    el("scale").textContent=`100px ≈ ${meters>=1000?(meters/1000).toFixed(1)+" km":Math.round(meters)+" m"}`;
  }
  function nearestCell(event){
    if(!scope||!projection)return null;
    const [x,y]=d3.pointer(event,el("map"));
    let closest=null,distance=event.pointerType==="touch"?28:18;
    for(const index of scope.baseCells){
      const p=screen([cells[index].longitude,cells[index].latitude]);
      const d=Math.hypot(p[0]-x,p[1]-y);
      if(d<distance){closest=index;distance=d;}
    }
    // At high zoom a cell's true polygon is larger than its center hit radius.
    if(closest===null){const path=event.target.closest?.("[data-cell-index]");if(path)closest=Number(path.dataset.cellIndex);}
    return closest;
  }
  svg.on("click.inspect",event=>{const index=nearestCell(event);if(index!==null)selectCell(index);});
  svg.on("pointermove.inspect",event=>{
    if(event.buttons)return;
    const index=nearestCell(event),tooltip=el("tooltip");
    tooltip.hidden=index===null;
    if(index===null)return;
    const [x,y]=d3.pointer(event,el("map"));
    tooltip.textContent=`${cellName(index)} · alias ${cells[index].aliases.length}개 · ${[...scope.roles.get(index)||[]].join(" / ")}`;
    tooltip.style.left=`${Math.max(6,Math.min(width-285,x+12))}px`;
    tooltip.style.top=`${Math.min(height-85,y+12)}px`;
  }).on("pointerleave.inspect",()=>el("tooltip").hidden=true);
  el("history-select").onchange=event=>selectHistory(event.target.value);
  let searchTimer;
  el("alias-search").oninput=event=>{clearTimeout(searchTimer);state.query=event.target.value;resetSelection();searchTimer=setTimeout(()=>render(true),160);};
  el("type-select").onchange=event=>{state.type=event.target.value;resetSelection();render(true);};
  el("clear").onclick=()=>{state.history="";state.query="";state.type="";resetSelection();el("history-select").value="";el("alias-search").value="";el("type-select").value="";render(true);};
  el("show-more").onclick=()=>{state.limit+=50;renderList();};
  el("zoom-in").onclick=()=>svg.call(zoom.scaleBy,1.6);
  el("zoom-out").onclick=()=>svg.call(zoom.scaleBy,1/1.6);
  el("fit").onclick=()=>drawMap(true);
  new ResizeObserver(()=>drawMap(true)).observe(el("map"));
  render(true);
})();
