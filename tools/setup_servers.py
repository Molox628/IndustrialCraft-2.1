#!/usr/bin/env python3
"""Prepare isolated server dependencies. Run ./build.sh first. No mod or game binaries are in the source archive."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import urllib.request
from zipfile import ZipFile

ROOT=Path(__file__).resolve().parents[1]
WORK=ROOT/'.work'
DEPS=WORK/'deps'
NEO='26.4.0.34-beta'
FORGE_MAVEN='https://maven.neoforged.net/releases'
FABRIC_MAVEN='https://maven.fabricmc.net'
ARCH_MAVEN='https://maven.architectury.dev'
MC='61082a6d523bb729ae1e775a0c3c74bdee576c27'


def fetch(url,target,digest=None):
    target.parent.mkdir(parents=True,exist_ok=True)
    if target.is_file() and (not digest or hashlib.sha1(target.read_bytes()).hexdigest()==digest):
        return target
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        download=Path(tmp)/target.name
        with urllib.request.urlopen(url,timeout=120) as stream,download.open('wb') as dest:
            shutil.copyfileobj(stream,dest)
        if digest and hashlib.sha1(download.read_bytes()).hexdigest()!=digest:
            raise RuntimeError('Incorrect artifact checksum for '+url)
        with ZipFile(download) as jar:
            if jar.testzip() is not None:
                raise RuntimeError('Invalid artifact '+url)
        download.replace(target)
    return target


def artifact(repository,group,artifact,version,folder=DEPS,classifier=''):
    filename=f'{artifact}-{version}{classifier}.jar'
    url='/'.join((repository,group.replace('.','/'),artifact,version,filename))
    return fetch(url,folder/filename)


def vanilla():
    home=Path(os.environ.get('GRADLE_USER_HOME',WORK/'gradle-home' if (WORK/'gradle-home').is_dir() else Path.home()/'.gradle'))
    bundled=home/'caches/fabric-loom/26.4/minecraft-server.jar'
    if not bundled.is_file() or hashlib.sha1(bundled.read_bytes()).hexdigest()!=MC:
        bundled=fetch(f'https://piston-data.mojang.com/v1/objects/{MC}/server.jar',WORK/'server-bundle.jar',MC)
    folder=DEPS/'vanilla'
    folder.mkdir(parents=True,exist_ok=True)
    with ZipFile(bundled) as jar:
        for section in ('libraries','versions'):
            for row in jar.read('META-INF/'+section+'.list').decode().splitlines():
                digest,_,name=row.split('\t')
                data=jar.read('META-INF/'+section+'/'+name)
                if hashlib.sha256(data).hexdigest()!=digest:
                    raise RuntimeError('Invalid embedded library '+name)
                target=folder/Path(name).name
                if not target.exists() or target.read_bytes()!=data:
                    target.write_bytes(data)


def prepare(target):
    artifact(ARCH_MAVEN,'dev.architectury','architectury-'+target,'23.2.3')
    if target=='neoforge':
        home=WORK/'neoforge'
        home.mkdir(parents=True,exist_ok=True)
        if not (home/'libraries/net/neoforged/neoforge'/NEO/'unix_args.txt').is_file():
            java=Path(os.environ['JAVA_HOME'])/'bin/java'
            installer=artifact(FORGE_MAVEN,'net.neoforged','neoforge',NEO,classifier='-installer')
            subprocess.run([java,'-jar',installer,'--installServer'],cwd=home,check=True)
    else:
        vanilla()
        artifact(FABRIC_MAVEN,'net.fabricmc.fabric-api','fabric-api','0.169.4+26.4')
        loader=DEPS/'loader'
        artifact(FABRIC_MAVEN,'net.fabricmc','fabric-loader','0.20.1',loader)
        artifact(FABRIC_MAVEN,'net.fabricmc','sponge-mixin','0.17.5+mixin.0.8.7',loader)
        for name in ('asm','asm-analysis','asm-commons','asm-tree','asm-util'):
            artifact(FABRIC_MAVEN,'org.ow2.asm',name,'9.10.1',loader)
    print('Ready',target)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('loader',choices=('both','fabric','neoforge'),default='both',nargs='?')
    loader=parser.parse_args().loader
    for target in (['fabric','neoforge'] if loader=='both' else [loader]):
        prepare(target)
