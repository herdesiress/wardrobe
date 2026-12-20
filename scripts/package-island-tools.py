from pathlib import Path
from zipfile import ZipFile, ZIP_STORED
from urllib.request import Request, urlopen
from urllib.parse import urlsplit
import os
import hashlib
import json
import sys

root = Path('build')
modules = root / 'island-tools-deps'
modules.mkdir(parents=True, exist_ok=True)
version_ids = (
    'v1IxPRs5',
    'FsIDUPGI',
    'pHWDw3Vc',
    'mn8Ev2Im',
    '5gm6MHc3',
    'H5PKdRcX',
)
version = sys.argv[1] if len(sys.argv) > 1 else '1.0.45'
output = root / f'libs/island-wardrobe-tools-{version}+1.21.11.jar'
base = root / f'libs/island-wardrobe-{version}.jar'
bundle = []
source_links = {
    'trident': 'https://github.com/pe3ep/Trident/tree/1.3.1',
    'noxesium': 'https://github.com/Noxcrew/noxesium/tree/v3.0.0',
    'yet_another_config_lib_v3': 'https://github.com/isXander/YetAnotherConfigLib',
    'cloth-config': 'https://github.com/shedaniel/cloth-config',
    'fabric-language-kotlin': 'https://github.com/FabricMC/fabric-language-kotlin',
    'compact-fishing-message': 'https://modrinth.com/mod/mcci-compact-fishing-message/version/FsIDUPGI',
}
for release_id in version_ids:
    with urlopen(Request(f'https://api.modrinth.com/v2/version/{release_id}',
                         headers={'User-Agent':'IslandWardrobe local build'}), timeout=15) as response:
        release = json.load(response)
    assert '1.21.11' in release['game_versions'] and 'fabric' in release['loaders'], release['id']
    artifact = next(f for f in release['files'] if f['primary'])
    path = modules / artifact['filename']
    if not path.exists():
        request = Request(artifact['url'], headers={'User-Agent': 'IslandWardrobe local build'})
        with urlopen(request, timeout=30) as response:
            content = response.read()
        if hashlib.sha512(content).hexdigest() != artifact['hashes']['sha512']:
            raise ValueError(f'Upstream digest mismatch: {path.name}')
        path.write_bytes(content)
    with path.open('rb') as source:
        if hashlib.file_digest(source, 'sha512').hexdigest() != artifact['hashes']['sha512']:
            raise ValueError(f'Cached upstream digest mismatch: {path.name}')
    with ZipFile(path) as archive:
        data = json.loads(archive.read('fabric.mod.json'))
    bundle.append((path, release, data))

default_relay = os.environ.get('ISLAND_WARDROBE_DEFAULT_RELAY', '').strip()
if default_relay:
    relay = urlsplit(default_relay)
    if (relay.scheme != 'https' or not relay.hostname or relay.username or relay.password
            or relay.query or relay.fragment or any(ord(char) <= 32 or ord(char) >= 127 for char in default_relay)):
        raise ValueError('Default relay must be a public HTTPS URL without credentials or a query')

with ZipFile(base) as original, ZipFile(output, 'w') as packaged:
    manifest = json.loads(original.read('fabric.mod.json'))
    manifest['name'] = 'Island Wardrobe and Tools'
    manifest['jars'] = [*manifest.get('jars', []),
                         *({'file': 'META-INF/jars/' + path.name} for path, _, _ in bundle)]
    for member in original.infolist():
        if member.filename != 'fabric.mod.json':
            packaged.writestr(member, original.read(member))
    packaged.writestr('fabric.mod.json', json.dumps(manifest, indent=2))
    if default_relay:
        packaged.writestr('island-wardrobe-relay.properties', 'url=' + default_relay + '\n')
    packaged.writestr('META-INF/ISLAND-TOOLS.txt', """Island Wardrobe and Tools for Fabric 1.21.11
Made by @herdesire.s on Discord.
Trident is by Pe3ep and SirArchibald97.
MCCI Compact Fishing Messages is by Wandering_Star71.
Country flag artwork: flag-icons 7.9.0, MIT, https://github.com/lipis/flag-icons.
Nested modules are unmodified. Their IDs, versions, and source links are in island-tools-modules.json.
Trident 1.3.1 corresponding source and license: https://github.com/pe3ep/Trident/tree/1.3.1
Compact Fishing Message 1.12 release: https://modrinth.com/mod/mcci-compact-fishing-message/version/FsIDUPGI
A nested module can be removed with its entry in fabric.mod.json if you prefer to supply it as a separate mod jar.
The Wardrobe tools are independent implementations and contain no MccInfo source or assets.
""")
    packaged.writestr('META-INF/island-tools-modules.json', json.dumps([
        {'id': data['id'], 'version': data['version'], 'modrinth_version': release['id'],
         'filename': path.name, 'license': data.get('license'), 'source': data.get('contact', {})}
        for path, release, data in bundle
    ], indent=2))
    for license_file in sorted(Path('licenses').glob('*.txt')):
        packaged.write(license_file, 'META-INF/licenses/' + license_file.name)
    for path, release, data in bundle:
        packaged.writestr('META-INF/upstream/' + data['id'] + '.txt',
                          f"{data['name']} {data['version']}\nLicense: {data.get('license')}\n"
                          f"Upstream release: https://modrinth.com/mod/{release['project_id']}/version/{release['id']}\n"
                          f"Source: {source_links[data['id']]}\n"
                          "The nested jar is unmodified and can be replaced by a compatible build.\n")
        packaged.write(path, 'META-INF/jars/' + path.name, compress_type=ZIP_STORED)

with ZipFile(output) as packaged:
    assert packaged.testzip() is None
    parsed = json.loads(packaged.read('fabric.mod.json'))
    for path, _, _ in bundle:
        installed = packaged.read('META-INF/jars/' + path.name)
        assert installed == path.read_bytes()
    assert parsed['depends']['minecraft'] == '1.21.11'
print(output)
