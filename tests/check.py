from pathlib import Path
from unittest.mock import patch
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

    def test_keep_world_restarts_only_on_clean_request(self):
        command = ['java','-jar','server.jar','nogui']
        tokens = []
        def run(cmd, *, env):
            self.assertEqual(command, cmd)
            token = env['DHG_KEEP_WORLD_TOKEN']
            self.assertNotIn(token, tokens)
            tokens.append(token)
            if len(tokens) == 1:
                (self.root / ('.dhg-restart-' + token)).write_text(token)
            return subprocess.CompletedProcess(cmd, 0)
        with patch.object(arena.subprocess, 'run', run):
            self.assertEqual(arena.keep_world_server(self.root, command), 0)
        self.assertEqual(len(tokens), 2)
        self.assertFalse(list(self.root.glob('.dhg-restart-*')))
        self.assertEqual(arena.arena(self.root), (self.world, self.token))

    def test_keep_world_no_retry_on_crash(self):
        def crash(cmd, *, env):
            token = env['DHG_KEEP_WORLD_TOKEN']
            (self.root / ('.dhg-restart-' + token)).write_text(token)
            return subprocess.CompletedProcess(cmd, 1)
        with patch.object(arena.subprocess, 'run', side_effect=crash) as run:
            self.assertEqual(arena.keep_world_server(self.root, ['java']), 1)
            run.assert_called_once()

    def test_link(self):
        try: (self.world/'escape').symlink_to(self.original, target_is_directory=True)
        except OSError:
            if os.name != 'nt': raise
            subprocess.run(['pwsh.exe','-NoLogo','-NoProfile','-NonInteractive','-File',
                            ROOT/'tests/junction.ps1','-Location',self.world/'escape',
                            '-Target',self.original],check=True)
        (self.world/arena.DONE).write_text(self.token)
        with self.assertRaises(RuntimeError): arena.retire(self.root,self.token,0)


class WorldResetTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.world = self.root / 'world'
        (self.world/'players').mkdir(parents=True)
        (self.world/'level.dat').write_bytes(b'level data')
        (self.world/'players'/'player.dat').write_bytes(b'gear and stats')
        self.props = self.root / 'server.properties'
        self.settings = b'level-name=world\r\nlevel-seed=fixed\r\nmotd=keep me\r\n'
        self.props.write_bytes(self.settings)
        self.token = 'a'*32
        self.marker = self.root / ('.dhg-reset-'+self.token)
        self.marker.write_text(self.token+'\n123\nworld', encoding='utf-8')

    def intact(self):
        self.assertEqual((self.world/'level.dat').read_bytes(), b'level data')
        self.assertEqual(self.props.read_bytes(),self.settings)
        self.assertTrue(self.marker.exists())

    def test_archive_before_new_seed(self):
        with patch.object(arena.secrets,'randbits',side_effect=[123,123+2**48,456]):
            backup = arena.reset_world(self.root,self.marker,self.token)
        self.assertFalse(self.world.exists())
        self.assertEqual(self.props.read_bytes(),self.settings.replace(b'fixed',b'456'))
        self.assertFalse(self.marker.exists())
        with zipfile.ZipFile(backup) as archive:
            self.assertIsNone(archive.testzip())
            self.assertEqual(archive.read('world/level.dat'), b'level data')
            self.assertEqual(archive.read('world/players/player.dat'), b'gear and stats')
            self.assertIn(b'123',archive.comment)

    def test_no_restart_on_stop_or_crash(self):
        for code in (0,1):
            def run(cmd, *, env):
                if code:
                    token = env['DHG_RESET_WORLD_TOKEN']
                    (self.root/('.dhg-reset-'+token)).write_text(token+'\n123\nworld')
                return subprocess.CompletedProcess(cmd,code)
            with patch.object(arena.subprocess,'run',side_effect=run) as call:
                self.assertEqual(arena.reset_world_server(self.root,['java']),code)
                call.assert_called_once()
            self.intact()

    def test_failed_backup_or_config_write_preserves_original(self):
        for failure in (patch.object(zipfile.ZipFile,'write',side_effect=OSError('disk full')),
                        patch.object(zipfile.ZipFile,'testzip',return_value='world/level.dat'),
                        patch.object(arena,'replace_properties',side_effect=OSError('read only'))):
            with failure, self.assertRaises((RuntimeError,OSError)):
                arena.reset_world(self.root,self.marker,self.token)
            self.intact()
            self.assertFalse(list((self.root/'backups').glob('*.partial')))

    def test_wrong_world_or_token(self):
        for request in ('b'*32+'\n123\nworld',self.token+'\n123\n../world',self.token+'\n123\nother'):
            self.marker.write_text(request)
            with self.assertRaises(RuntimeError):
                arena.reset_world(self.root,self.marker,self.token)
            self.intact()

    def test_link_in_world(self):
        try: (self.world/'escape').symlink_to(self.root,target_is_directory=True)
        except OSError:
            if os.name != 'nt': raise
            subprocess.run(['pwsh.exe','-NoLogo','-NoProfile','-NonInteractive','-File',
                            ROOT/'tests/junction.ps1','-Location',self.world/'escape','-Target',self.root],check=True)
        with self.assertRaises(RuntimeError):
            arena.reset_world(self.root,self.marker,self.token)
        self.intact()


class Packages(unittest.TestCase):
    def test_distributions(self):
        repo = 'https://github.com/Foamfish01/Polaris-Manhunt'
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
                    self.assertIn('dhg/client/ClientConfig.class',jar.namelist())
                    self.assertIn('dhg/Teammates.class',jar.namelist())
                    self.assertIn('dhg/CrouchTimer.class',jar.namelist())
                    self.assertIn('dhg/client/TeammateHud.class',jar.namelist())
                    if loader == 'fabric':
                        metadata=json.loads(jar.read('fabric.mod.json'))
                        self.assertEqual(metadata['entrypoints']['voicechat'],['dhg.voice.PolarisVoicePlugin'])
                        self.assertNotIn('voicechat',metadata['depends'])
                        self.assertEqual(metadata['name'],'Polaris Manhunt')
                        self.assertEqual(metadata['contact']['homepage'],repo)
                        self.assertEqual(metadata['contact']['sources'],repo)
                        self.assertEqual(metadata['contact']['issues'],repo+'/issues')
                        self.assertEqual(metadata['id'],'diversityhunter')
                        icon=metadata['icon']
                        description=metadata['description']
                        self.assertEqual(metadata['entrypoints']['modmenu'],['dhg.client.ModMenuIntegration'])
                        self.assertNotIn('modmenu',metadata['depends'])
                        for lang in ('zh_cn','en_us'):
                            labels=json.loads(jar.read(f'assets/diversityhunter/lang/{lang}.json'))
                            self.assertEqual(labels['modmenu.nameTranslation.diversityhunter'],metadata['name'])
                            summary=labels['modmenu.summaryTranslation.diversityhunter']
                            self.assertIn('高度客制化' if lang=='zh_cn' else 'highly customizable',summary)
                            self.assertTrue(labels['modmenu.descriptionTranslation.diversityhunter'])
                        self.assertEqual(json.loads(jar.read('fabric.mod.json'))['depends']['minecraft'],'='+version)
                    else:
                        info = 'META-INF/'+('neoforge.' if loader=='neoforge' else '')+'mods.toml'
                        data = tomllib.loads(jar.read(info).decode())
                        mod=data['mods'][0]
                        voice=next(v for v in data['dependencies']['diversityhunter'] if v['modId']=='voicechat_api')
                        self.assertEqual(voice['type'] if loader=='neoforge' else voice['mandatory'],
                                         'optional' if loader=='neoforge' else False)
                        self.assertEqual(mod['displayName'],'Polaris Manhunt')
                        self.assertEqual(mod['displayURL'],repo)
                        self.assertEqual(data['issueTrackerURL'],repo+'/issues')
                        self.assertEqual(mod['modId'],'diversityhunter')
                        icon=mod['logoFile']
                        description=mod['description']
                        self.assertEqual(data['dependencies']['diversityhunter'][0]['versionRange'],'['+version+']')
                        self.assertIn('dhg/entry/'+('Forge' if loader=='forge' else 'NeoForge')+'Entry.class',jar.namelist())
                    self.assertIn('高度客制化的猎人游戏',description)
                    self.assertEqual(icon,'assets/diversityhunter/textures/polaris.png')
                    self.assertEqual(jar.read(icon),(ROOT/'resources'/icon).read_bytes())
                    self.assertFalse(any(n.startswith('net/minecraft/') for n in jar.namelist()))


if __name__ == '__main__':
    javabin = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
    target = ROOT/'build/tests'
    target.mkdir(parents=True,exist_ok=True)
    subprocess.run([javabin/'javac','-encoding','UTF-8','-d',target,ROOT/'src/dhg/Rules.java',
                    ROOT/'src/dhg/Brand.java',ROOT/'src/dhg/Match.java',ROOT/'tests/MatchTest.java',
                    ROOT/'src/dhg/RestartTimer.java',ROOT/'tests/RestartTimerTest.java',
                    ROOT/'src/dhg/CrouchTimer.java',ROOT/'src/dhg/TrackingFrame.java',ROOT/'tests/TrackingFrameTest.java',
                    ROOT/'src/dhg/client/HudLayout.java',ROOT/'tests/HudLayoutTest.java',
                    ROOT/'src/dhg/client/GearPresets.java',ROOT/'tests/GearPresetsTest.java'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.client.HudLayoutTest'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.client.GearPresetsTest'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.MatchTest'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.RestartTimerTest'],check=True)
    subprocess.run([javabin/'java','-cp',target,'dhg.TrackingFrameTest'],check=True)
    cache=Path(os.environ.get('DHG_CACHE',ROOT/'build/cache'))
    gson=os.environ.get('POLARIS_GSON') or next(cache.glob('*/lib/gson-*.jar'),None)
    if not gson:raise FileNotFoundError('Run build.py first or set POLARIS_GSON to the Minecraft Gson jar')
    config_cp=os.pathsep.join(map(str,[target,gson]))
    subprocess.run([javabin/'javac','-proc:none','-encoding','UTF-8','-cp',config_cp,'-d',target,
                    ROOT/'src/dhg/client/ClientConfig.java',ROOT/'src/dhg/client/HudStyle.java',
                    ROOT/'tests/ClientConfigTest.java'],check=True)
    with tempfile.TemporaryDirectory() as tmp:
        for case in ('fresh','migrate','restart','manual','future','bad','bad-group'):
            folder=Path(tmp)/('migrate' if case=='restart' else case)
            result=subprocess.run([javabin/'java','-cp',config_cp,'dhg.client.ClientConfigTest',folder,case],
                                  stderr=subprocess.PIPE)
            if result.returncode:raise AssertionError((case,result.stderr.decode(errors='replace')))
    print('Client settings: 7 cases passed')
    api=cache/'voicechat-api.jar'
    cp=os.pathsep.join(map(str,[target,api]))
    subprocess.run([javabin/'javac','-proc:none','-encoding','UTF-8','-cp',cp,'-d',target,
                    ROOT/'src/dhg/TeamVoice.java',ROOT/'src/dhg/voice/PolarisVoicePlugin.java',ROOT/'tests/VoiceTest.java'],check=True)
    subprocess.run([javabin/'java','-cp',cp,'dhg.VoiceTest'],check=True)
    unittest.main(verbosity=2)
