#!/usr/bin/env python3
"""Isolated full-attack IC2 26.4.14 experiment. No game/client edits or game distribution."""
import argparse,csv,hashlib,importlib.util,itertools,os,shutil,subprocess,sys,tempfile
from pathlib import Path

HERE=Path(__file__).resolve().parent
TARGETS=('cow','zombie','iron_golem','player')
ARMOR=('none','iron','diamond','nano','quantum','nano_empty','quantum_empty','hazmat')
EFFECTS=('none','strength','resistance')
WEAPONS=[('empty',-1,False),('drill',1000,False),('diamond_drill',1000,False),
         *(('chainsaw',c,False) for c in (0,99,100,101,10000)),('nano_saber',1000,False),
         *(('nano_saber',c,True) for c in (0,399,400,401,2399,2400,4399,4400,6399,6400,8399,8400,160000))]
MORE=[(name,1000,False) for name in ('iridium_drill','electric_hoe','electric_treetap','mining_laser','wind_meter',
       'electric_wrench','scanner','advanced_scanner','obscurator')]
MORE.extend((name,0,False) for name in ('bronze_axe','bronze_hoe','bronze_shovel','bronze_sword','bronze_pickaxe','wrench_new','crowbar'))
MORE.extend((name,0,False) for name in ('drill','diamond_drill','iridium_drill','electric_hoe','electric_treetap','mining_laser','wind_meter'))
MORE.extend([('chainsaw',30000,False),('nano_saber',160000,False)])

def jobs(kind):
    if kind=='pilot':
        groups=[(TARGETS,('none','iron','nano','quantum','hazmat'),EFFECTS,(WEAPONS[0],WEAPONS[5],WEAPONS[10],WEAPONS[-1]))]
    else:
        groups=[(TARGETS,ARMOR,EFFECTS,WEAPONS)]
        if kind=='all':
            groups.append((TARGETS,('none','diamond','nano'),EFFECTS,MORE))
    for options in groups:
        for enemy,kit,effect,(name,charge,active) in itertools.product(*options):
            yield '\t'.join((enemy,kit,effect,name,str(charge),str(active).lower()))

def install(home,target,java,project):
    base=home/'helper'
    (base/'start').mkdir(parents=True)
    source=(project/'tools/fresh_test.py').read_text()
    (base/'fresh_test.py').write_text(source.replace('ic2_fresh','ic2_impact_probe').replace('IC2 Survival Probe','IC2 Impact Probe'))
    shutil.copyfile(HERE/'Starter.java',base/'start/Starter.java')
    spec=importlib.util.spec_from_file_location('impact_installer',base/'fresh_test.py')
    module=importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.install(home,target,java)
    (home/'mods/early.jar').rename(home/'mods/impact-probe.jar')

def run(target,project,dest,java,specs):
    from server_test import prepare,Console
    with tempfile.TemporaryDirectory(prefix='isolated-'+target+'-',dir=dest) as folder:
        home=Path(folder)
        cmd=prepare(home,target,java)
        cmd.insert(1,'-Djava.io.tmpdir='+str(home))
        jar=home/'mods/ic2.jar'
        digest=hashlib.sha256(jar.read_bytes()).hexdigest()
        print(target,digest,len(specs),'cases',flush=True)
        if digest!=hashlib.sha256((project/'build/libs'/f'ic2-26.4-{target}.jar').read_bytes()).hexdigest():
            raise SystemExit('Unexpected IC² build')
        (dest/(target+'-sha256.txt')).write_text(digest+'  ic2-26.4-'+target+'.jar\n')
        props=home/'server.properties'
        if 'server-ip=127.0.0.1\n' not in props.read_text() or 'server-port=0\n' not in props.read_text():
            raise ValueError('Require loopback and an ephemeral port')
        with props.open('a') as f:
            f.write('\nmax-tick-time=180000\npvp=true\ngamemode=survival\nspawn-protection=0\ndifficulty=normal\n')
        (home/'impacts.input').write_text('\n'.join(specs)+'\n')
        install(home,target,java,project)
        log=dest/(target+'.log')
        with log.open('w') as write,log.open(encoding='utf-8',errors='replace') as read:
            job=subprocess.Popen(cmd,cwd=home,stdin=subprocess.PIPE,stdout=write,stderr=subprocess.STDOUT,text=True)
            game=Console(job,read)
            try:
                game.until('IC2_IMPACT_END',190)
            finally:
                if job.poll() is None:
                    try:
                        game.send('stop')
                        job.wait(timeout=60)
                    except (BrokenPipeError,subprocess.TimeoutExpired):
                        job.kill()
                        job.wait()
                job.stdin.close()
                if (home/'out.tsv').is_file():
                    shutil.copyfile(home/'out.tsv',dest/(target+'.tsv'))
        if job.returncode or f'IC2_IMPACT_PASS {len(specs)} ' not in log.read_text(errors='replace'):
            raise SystemExit('Probe failed, see '+str(log))
        with (dest/(target+'.tsv')).open() as stream:
            rows=list(csv.DictReader(stream,delimiter='\t'))
        if len(rows)!=len(specs):raise ValueError('Wrong row count')
        for spec,r in zip(specs,rows):
            if ('\t'.join(r[k] for k in ('target','armor','effect','tool','charge','active'))!=spec
                 or r['inWorld']!='true' or r['error'] or r['hpBefore']!='200.0' or r['attackScale']!='1.0'):
                raise AssertionError(r)
        print('PASS',target,len(rows),'registered survival hits',flush=True)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--project',type=Path,default=HERE.parent.parent)
    parser.add_argument('--accept-eula',action='store_true',required=True)
    parser.add_argument('--target',choices=['fabric','neoforge','both'],default='both')
    parser.add_argument('--sample',choices=['pilot','paired','all'],default='all')
    parser.add_argument('--out',default='measurements')
    args=parser.parse_args()
    project=args.project.resolve()
    sys.path.insert(0,str(project/'tools'))
    dest=(HERE/args.out).resolve()
    if dest.parent!=HERE:raise ValueError('Output must be a direct subfolder')
    dest.mkdir(exist_ok=True)
    java=Path(os.environ['JAVA_HOME'])/'bin/java'
    specs=list(jobs(args.sample))
    if len(set(specs))!=len(specs):raise AssertionError('Duplicate scenario')
    (dest/'input.tsv').write_text('target\tarmor\teffect\ttool\tcharge\tactive\n'+'\n'.join(specs)+'\n')
    players=('fabric','neoforge') if args.target=='both' else (args.target,)
    for target in players:run(target,project,dest,java,specs)
    if args.target=='both':
        from compare import compare_platforms
        compare_platforms(dest)
if __name__=='__main__':main()
