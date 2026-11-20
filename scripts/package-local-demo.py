"""Unpack the shipped application classes into a separate mock-only demo classpath."""
from hashlib import sha256
from pathlib import Path, PurePosixPath
import os
import shutil
import sys
from xml.etree import ElementTree
from zipfile import ZipFile

if len(sys.argv) != 3:
    raise SystemExit("Usage: python3 scripts/package-local-demo.py <backend-directory> <new-output-directory>")
build, evidence = (Path(value).resolve() for value in sys.argv[1:])
if evidence.exists():
    raise SystemExit("Choose a new output directory.")
jar = build / "target/service-request-workflow-0.0.1-SNAPSHOT.jar"
report = build / "target/surefire-reports/TEST-com.lowell.servicerequest.D12WriterApiTests.xml"
os.umask(0o077)
runtime = evidence / "demo-runtime"
classes, libs = runtime / "classes", runtime / "lib"
classes.mkdir(parents=True)
libs.mkdir()
prefix = "BOOT-INF/classes/"
with ZipFile(jar) as artifact:
    if artifact.testzip() or len(set(artifact.namelist())) != len(artifact.namelist()):
        raise SystemExit("Invalid JAR")
    entries = artifact.namelist()
    if any("LocalDemo" in x for x in entries):
        raise SystemExit("Mock fixture unexpectedly packaged in the production JAR")
    for member in entries:
        if member.startswith(prefix) and not member.endswith("/"):
            name = PurePosixPath(member.removeprefix(prefix))
            if name.is_absolute() or ".." in name.parts:
                raise SystemExit("Unexpected archive path")
            dest = classes.joinpath(*name.parts)
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(artifact.read(member))
    assets = [name for name in entries if name.startswith(prefix + "ui/frontend/assets/") and not name.endswith("/")]
    if not assets or prefix + "ui/frontend/index.html" not in entries:
        raise SystemExit("Packaged UI absent")
    locked = {Path(name).name: sha256(artifact.read(name)).hexdigest()
              for name in entries if name.startswith("BOOT-INF/lib/") and name.endswith(".jar")}
    for member in ["ui/frontend/index.html", "ui/signin.html", "ui/signout.html", *[a.removeprefix(prefix) for a in assets]]:
        print("PACKAGED", member, sha256((classes/member).read_bytes()).hexdigest(), sep="\t")

namespace = Path("com/lowell/servicerequest/demo")
(classes / namespace).mkdir(parents=True)
fixture = sorted((build / "target/test-classes" / namespace).glob("LocalDemo*.class"))
if {f.name for f in fixture} != {"LocalDemo.class", "LocalDemo$Fixture.class"}:
    raise SystemExit("Missing demo classes")
for source in fixture:
    shutil.copy2(source, classes / namespace / source.name)

prop = ElementTree.parse(report).find("./properties/property[@name='surefire.test.class.path']")
if prop is None:
    raise SystemExit("Run the verified backend test build first to record its classpath.")
classpath = prop.attrib["value"].split(os.pathsep)
actual = set()
for filename in classpath:
    src = Path(filename)
    if not src.is_file() or src.suffix != ".jar":
        continue
    if src.name.startswith(("mysql-connector-j-", "HikariCP-", "spring-boot-jarmode-tools-")):
        print("EXCLUDED", src.name, sep="\t")
        continue
    if src.name in actual:
        raise SystemExit(f"Duplicate runtime JAR: {src.name}")
    actual.add(src.name)
    digest = sha256(src.read_bytes()).hexdigest()
    if src.name in locked and digest != locked[src.name]:
        raise SystemExit(f"Different dependency from Boot JAR: {src.name}")
    shutil.copy2(src, libs/src.name)
    print("DEPENDENCY", src.name, digest, sep="\t")
if actual & set(locked) != {name for name in locked if not name.startswith(("mysql-connector-j-", "HikariCP-", "spring-boot-jarmode-tools-"))}:
    raise SystemExit("Demo runtime lacks a packaged dependency")
if len(list(libs.glob("mockito-core-*.jar"))) != 1:
    raise SystemExit("Expected one Mockito boot agent")
