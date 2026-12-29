"""Validate and install only our generated JAR; never overwrite an existing mod."""
from pathlib import Path
import hashlib
import json
import sys
import zipfile

root = Path(__file__).resolve().parents[1]
source = root / 'build/libs/virtual-ores-0.4.1.jar'
target = root.parent / 'mods' / source.name
with zipfile.ZipFile(source) as archive:
    names = archive.namelist()
    if archive.testzip() is not None:
        raise RuntimeError('Corrupt build artifact')
    required = {'META-INF/neoforge.mods.toml', 'virtualores.mixins.json',
                'META-INF/LICENSE', 'local/virtualores/VirtualOres.class',
                'local/virtualores/OreProfile.class', 'local/virtualores/WorldProfileIO.class',
                'local/virtualores/WorldPresets.class',
                'local/virtualores/FilamentField.class',
                'local/virtualores/DepthHeight.class', 'local/virtualores/TerrainSurface.class',
                'local/virtualores/client/OreSetupScreen.class',
                'local/virtualores/client/CompactButton.class',
                'local/virtualores/client/BlockPickerScreen.class',
                'local/virtualores/client/GeologyPreview.class',
                'local/virtualores/client/OrePreviewColors.class',
                'local/virtualores/client/PreviewMesh.class',
                'local/virtualores/client/PreviewDimension.class',
                'local/virtualores/mixin/CreateWorldScreenMixin.class',
                'local/virtualores/mixin/CreateWorldGameTabMixin.class'}
    if not required.issubset(names):
        raise RuntimeError('Missing metadata, mixins, license, or entrypoint')
    if any('/test/' in name or '/testclient/' in name or '/virtualores_test/' in name or name.startswith(('net/', 'org/', 'com/', 'data/')) for name in names):
        raise RuntimeError('Unexpected tests or bundled dependency classes in production JAR')
    mixins = json.loads(archive.read('virtualores.mixins.json'))
    if (not mixins.get('required')
            or set(mixins.get('mixins', [])) != {'OreFeatureMixin', 'LevelChunkMixin'}
            or mixins.get('client') != ['CreateWorldScreenMixin', 'CreateWorldGameTabMixin']):
        raise RuntimeError('Unexpected common/client Mixin configuration')
    metadata = archive.read('META-INF/neoforge.mods.toml').decode('utf-8')
    if 'version="0.4.1"' not in metadata:
        raise RuntimeError('Unexpected artifact version')

payload = source.read_bytes()
digest = hashlib.sha256(payload).hexdigest()
if '--install' in sys.argv:
    duplicates = [p.name for p in target.parent.glob('*.jar') if 'virtual-ores' in p.name or 'virtualores' in p.name]
    if duplicates:
        raise FileExistsError('Refusing to overwrite or install duplicate versions: ' + ', '.join(duplicates))
    with target.open('xb') as output:
        output.write(payload)
    if hashlib.sha256(target.read_bytes()).hexdigest() != digest:
        raise RuntimeError('Installed artifact hash mismatch')
    print('INSTALLED:', target)

report = {'artifact': str(source.relative_to(root)), 'sha256': digest,
          'production_only': True, 'installed': '--install' in sys.argv,
          'installed_path': str(target) if '--install' in sys.argv else None,
          'scope': 'Dimension-scoped per-world profiles; modded catalog and NeoForge biome modifiers; standard ore features suppressed; full modpack requires testing'}
(root / 'build/artifact-verification.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
print('PRODUCTION ARTIFACT CHECKS PASSED')
print('SHA256:', digest)
