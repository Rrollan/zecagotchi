"""Build the Windows x64 bundle from the common JVM application on any host."""
from pathlib import Path
from hashlib import sha256
import subprocess
from zipfile import ZipFile, ZIP_DEFLATED
import sys

base=Path(__file__).resolve().parent
cache=base/'build/win'
cache.mkdir(parents=True,exist_ok=True)
def fetch(url, name, checksum):
    dest=cache/name
    if not dest.exists():
        subprocess.run(['curl','--fail','--location','--retry','2',url,'--output',str(dest)],check=True)
    if sha256(dest.read_bytes()).hexdigest()!=checksum:
        raise ValueError("Unexpected artifact digest for "+name)
    return dest
runtime=fetch('https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jre_x64_windows_hotspot_21.0.13.1_2.zip',
              'jre.zip','e15ee1e54a5a3b38027a09cedfa87bc3348d7dd3ce50866dd3d9671d7fffc6c1')
jars=[p for p in (base/'build/bundle').glob('*.jar') if '-natives-' not in p.name]
if not any(p.name=='pip-islands.jar' for p in jars):
    sys.exit("First run ./gradlew -p desktop bundle")
for lib,digest in {
    'lwjgl':'a8d8edda34718bf70f68d14de1295b5bfc0f477a9607a3a9705d9e2d88538a8c',
    'lwjgl-glfw':'7492d3f62a868f857173d85360bb58716cd3fe8563da18419dde858aed2deb41',
    'lwjgl-opengl':'b54a9d98686284947270e11e94c02aa15c30522119e7b80fcf0c98da6fa3c83c'
}.items():
    name=f'{lib}-3.3.6-natives-windows.jar'
    jars.append(fetch(f'https://repo.maven.apache.org/maven2/org/lwjgl/{lib}/3.3.6/{name}',name,digest))
launcher=r'''@echo off
setlocal
pushd "%~dp0"
start "Zecagotchi" "runtime\bin\javaw.exe" -Djava.awt.headless=true -cp "app\*" com.solagotchi.DesktopKt
popd
'''
dest=Path(sys.argv[1]) if len(sys.argv)>1 else base/'build/Zecagotchi-Windows-x64.zip'
with ZipFile(dest,'w',ZIP_DEFLATED,compresslevel=5) as out:
    with ZipFile(runtime) as raw:
        for entry in raw.infolist():
            if entry.is_dir():continue
            out.writestr('Zecagotchi/runtime/'+entry.filename.split('/',1)[1],raw.read(entry))
    for jar in jars:out.write(jar,'Zecagotchi/app/'+jar.name)
    out.writestr("Zecagotchi/Zecagotchi.cmd",launcher.replace('\n','\r\n'))
    out.write(base/'README.md','Zecagotchi/README.md')
    out.write(base.parent/'docs/Nunito-OFL.txt','Zecagotchi/Nunito-OFL.txt')
with ZipFile(dest) as archive:
    assert archive.testzip() is None
    assert archive.read("Zecagotchi/runtime/bin/javaw.exe").startswith(b'MZ')
    assert len([n for n in archive.namelist() if 'natives-windows' in n])==3
print(dest)
