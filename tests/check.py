from pathlib import Path
import sys, unittest, tempfile, subprocess, os, json, zipfile, tomllib

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'server'))
import arena


class ArenaTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.original = self.root/'world'
        self.original.mkdir()
        (self.original/'level.dat').write_bytes(b'preserve')
        self.world, self.token = arena.arena(self.root)
        (self.world/'level.dat').write_bytes(b'test')

    def tearDown(self):
        self.assertEqual((self.original/'level.dat').read_bytes(), b'preserve')

    def test_resume_and_retire(self):
        self.assertEqual(arena.arena(self.root), (self.world,self.token))
        self.assertFalse(arena.retire(self.root,self.token,0))
        (self.world/arena.DONE).write_text(self.token)
        self.assertFalse(arena.retire(self.root,self.token,1))
        self.assertTrue(self.world.exists())
        self.assertTrue(arena.retire(self.root,self.token,0))
        self.assertFalse(self.world.exists())
        self.assertNotEqual(arena.arena(self.root)[1],self.token)

    def test_mismatch(self):
        (self.world/arena.DONE).write_text('0'*32)
        with self.assertRaises(RuntimeError): arena.retire(self.root,self.token,0)
        (self.world/arena.OWNER).write_text('1'*32)
        with self.assertRaises(RuntimeError): arena.verify(self.root,self.token)
        with self.assertRaises(RuntimeError): arena.verify(self.root,'../world')
        self.assertTrue(self.world.exists())

    def test_link(self):
        try: (self.world/'escape').symlink_to(self.original, target_is_directory=True)
        except OSError:
            if os.name != 'nt': raise
            subprocess.run(['pwsh.exe','-NoLogo','-NoProfile','-NonInteractive','-File',
                            ROOT/'tests/junction.ps1','-Location',self.world/'escape',
                            '-Target',self.original],check=True)
        (self.world/arena.DONE).write_text(self.token)
        with self.assertRaises(RuntimeError): arena.retire(self.root,self.token,0)


class Packages(unittest.TestCase):
    def test_distributions(self):
        for version in json.loads((ROOT/'versions.json').read_bytes())['versions']:
            for loader in ('fabric','forge','neoforge'):
                files = list(Path(os.environ.get('POLARIS_TEST_DIST',ROOT/'dist')).glob(f'*-mc{version}-{loader}.jar'))
                self.assertEqual(len(files),1)
                self.assertTrue(files[0].name.startswith('PolarisManhunt-'))
                with zipfile.ZipFile(files[0]) as jar:
                    self.assertIsNone(jar.testzip())
                    mixins = json.loads(jar.read('diversityhunter.mixins.json'))
                    for name in mixins['mixins'] + mixins['client']:
                        self.assertIn('dhg/mixin/'+name+'.class',jar.namelist())
                    self.assertIn('dhg/voice/PolarisVoicePlugin.class',jar.namelist())
                    self.assertIn('TeamChatHook',mixins['mixins'])
                    self.assertFalse(any(n.startswith('de/maxhenkel/') for n in jar.namelist()))
                    self.assertEqual('dhg/client/ModMenuIntegration.class' in jar.namelist(),loader=='fabric')
                    if loader == 'fabric':
                        metadata=json.loads(jar.read('fabric.mod.json'))
                        self.assertEqual(metadata['entrypoints']['voicechat'],['dhg.voice.PolarisVoicePlugin'])
                        self.assertNotIn('voicechat',metadata['depends'])
                        self.assertEqual(metadata['name'],'Polaris Manhunt')
                        self.assertEqual(metadata['id'],'diversityhunter')
                        icon=metadata['icon']
                        description=metadata['description']
                        self.assertEqual(metadata['entrypoints']['modmenu'],['dhg.client.ModMenuIntegration'])
                        self.assertEqual(json.loads(jar.read('fabric.mod.json'))['depends']['minecraft'],'='+version)
                    else:
                        info = 'META-INF/'+('neoforge.' if loader=='neoforge' else '')+'mods.toml'
                        data = tomllib.loads(jar.read(info).decode())
                        mod=data['mods'][0]
                        voice=next(v for v in data['dependencies']['diversityhunter'] if v['modId']=='voicechat_api')
                        self.assertEqual(voice['type'] if loader=='neoforge' else voice['mandatory'],
                                         'optional' if loader=='neoforge' else False)
                        self.assertEqual(mod['displayName'],'Polaris Manhunt')
                        self.assertEqual(mod['modId'],'diversityhunter')
                        icon=mod['logoFile']
                        description=mod['description']
                        self.assertEqual(data['dependencies']['diversityhunter'][0]['versionRange'],'['+version+']')
                        self.assertIn('dhg/entry/'+('Forge' if loader=='forge' else 'NeoForge')+'Entry.class',jar.namelist())
                    self.assertIn('高度可自定义的猎人游戏',description)
                    self.assertEqual(icon,'assets/diversityhunter/textures/polaris.png')
                    self.assertEqual(jar.read(icon),(ROOT/'resources'/icon).read_bytes())
                    self.assertFalse(any(n.startswith('net/minecraft/') for n in jar.namelist()))


if __name__ == '__main__':
    javabin = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
    target = ROOT/'build/tests'
    target.mkdir(parents=True,exist_ok=True)
    subprocess.run([javabin/'javac','-encoding','UTF-8','-d',target,ROOT/'src/dhg/Rules.java',
                    ROOT/'src/dhg/Brand.java',ROOT/'src/dhg/Match.java',ROOT/'tests/MatchTest.java',
                    ROOT/'src/dhg/TrackingFrame.java',ROOT/'tests/TrackingFrameTest.java',
                    ROOT/'src/dhg/client/HudLayout.java',ROOT/'tests/HudLayoutTest.java',
                    ROOT/'src/dhg/client/GearPresets.java',ROOT/'tests/GearPresetsTest.java'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.client.HudLayoutTest'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.client.GearPresetsTest'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.MatchTest'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.TrackingFrameTest'],check=True)
    api=Path(os.environ.get('DHG_CACHE',ROOT/'build/cache'))/'voicechat-api.jar'
    cp=os.pathsep.join(map(str,[target,api]))
    subprocess.run([javabin/'javac','-proc:none','-encoding','UTF-8','-cp',cp,'-d',target,
                    ROOT/'src/dhg/TeamVoice.java',ROOT/'src/dhg/voice/PolarisVoicePlugin.java',ROOT/'tests/VoiceTest.java'],check=True)
    subprocess.run([javabin/'java','-cp',cp,'dhg.VoiceTest'],check=True)
    unittest.main(verbosity=2)
