#!/usr/bin/env python3
"""Exercise the static report in disposable, offline headless browser profiles."""
import argparse
from pathlib import Path
import subprocess
import tempfile
import re

CHECK = r"""
<script>
addEventListener("load",async()=>{
 let result="PASS";
 let log=[];
 const check = (ok,label)=>{if (!ok)throw new Error(label);log.push(label)};
 const send = (selector,value,event='input')=>{
   const element=document.querySelector(selector);
   element.value=value;
   element.dispatchEvent(new Event(event,{bubbles:true}));
 };
 const click = selector=>document.querySelector(selector).click();
 const act = name=>click('[data-act="'+name+'"]');
 const fits=()=>{
  if(document.documentElement.scrollWidth>window.innerWidth+1)return false;
  for (const img of document.querySelectorAll('.crop')){
   const a=img.getBoundingClientRect(),b=img.parentElement.getBoundingClientRect();
   if(a.width<100||a.left<b.left-1||a.right>b.right+1||a.bottom>b.bottom+1)return false;
  }
  return true;
 };
 try {
  check(document.querySelectorAll(".pick").length===104&&fits(),"panel-size");
  check(Array.from(document.querySelectorAll('img')).every(el=>el.complete&&el.naturalWidth>0),"screens");
  act('hitboxes');
  check(document.querySelectorAll('.box').length===4,"generator-slots");
  act("slot-1");
  check(document.querySelectorAll(".slotlist .tag").length>0,"select-slot");
  click(".slotlist .tag");
  check(document.querySelectorAll(".pick").length===628&&fits(),"slot-to-item");
  send('#q',"iawpy-does-not-exist");
  check(document.querySelectorAll(".pick").length===0,"empty-search");
  act('reset');
  send('#q',"электропила");
  check(document.querySelectorAll(".pick").length===2&&fits(),"ru-search");
  click("#next");
  check(document.querySelectorAll('#view img').length===2,'paired-icons');
  check(document.getElementById('sub').textContent.includes("charge=30000"),"charge");
  act("advanced");
  check(document.querySelectorAll(".hover")[1].textContent.includes("ic2:chainsaw"),"technical");
  click('[data-port="neoforge"]');
  check(document.querySelector(".current img").src.includes("neoforge"),"other-loader");
  send('#q',"");
  send('#filter',"pose","change");
  check(document.querySelectorAll(".pick").length===2,"left-hand");
  act("tab-panels");
  send('#q',"nuclear_reactor");
  act("overlay");
  act("fill-50");
  send("#cut",30);
  check(document.querySelector('.splitter').style.left==="30%"&&fits(),"reactor-overlay");
  check(document.querySelectorAll("tbody tr").length===10,"gauge-table");
  act("tab-scenes");
  send('#filter',"effects","change");
  check(document.querySelectorAll(".pick").length===5&&fits(),"effects");
  act("tab-line");
  check(document.querySelectorAll(".pick").length===8&&fits(),"checkpoints");
  send("#scrub","539");
  check(document.querySelector("#sum").textContent.replace(/\s/g,"")==="4000EU","energy");
  check(document.querySelector("#tick").textContent==="540 / 540","end");
  click("#prev");
  check(document.getElementById("prev").disabled,"first");
  click("#next");
  check(document.querySelector("#sub").textContent.includes("BATBOX")&&fits(),"battery");
 }catch(ex){result="FAIL "+ex.message}
 document.body.replaceChildren();
 const output=document.createElement("pre");
 output.id="report-test";
 output.textContent=result+" ["+log.join(" ")+"]";
 document.body.append(output);
});
</script>
"""


def test(path,browser):
    source=path.read_text(encoding="utf-8")
    with tempfile.NamedTemporaryFile("w",suffix=".html",prefix="review-check-",dir=path.parent,encoding="utf-8") as testfile:
        testfile.write(source.replace("</body>", CHECK+"</body>"))
        testfile.flush()
        for width in (1370,920,768,390,320):
            with tempfile.TemporaryDirectory() as profile:
                job=subprocess.run([str(browser),"--headless","--disable-gpu","--no-first-run","--disable-background-networking",
                      "--user-data-dir="+profile,f"--window-size={width},950","--virtual-time-budget=9000",
                      "--dump-dom",Path(testfile.name).as_uri()],capture_output=True,text=True,timeout=40,check=True)
            match=re.search(r'<pre id="report-test">(.*?)</pre>',job.stdout)
            if not match:
                raise RuntimeError(str(re.findall(r"<h1.*?</h1>|<pre.{0,180}",job.stdout)[-3:])+" "+job.stderr[-900:])
            print(width,match[1])
            if not match[1].startswith("PASS "):
                raise SystemExit(1)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report",type=Path)
    parser.add_argument("--browser",type=Path,required=True,help="Chromium browser executable")
    args=parser.parse_args()
    test(args.report.resolve(),args.browser)
