"""Serve only generated fixture fragments. Run after building the host CLI."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import http.client
import json
import subprocess
import tempfile
import time
from urllib.parse import urlsplit
import uuid

cli = Path(__file__).resolve().parents[1] / "build/host/core/kotolia_cli"

def run():
    with tempfile.TemporaryDirectory() as root, ThreadPoolExecutor(2) as pool:
        folder = Path(root)/'incoming'
        folder.mkdir()
        proc = subprocess.Popen([cli,root],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True)
        token,task=str(uuid.uuid4()),str(uuid.uuid4())
        def call(op,**kw):
            proc.stdin.write(json.dumps(dict(op=op,id=task,token=token,**kw))+'\n')
            proc.stdin.flush()
            result=json.loads(proc.stdout.readline())
            assert 'error' not in result,result
            return result
        def read(item,header=None):
            url=urlsplit(item)
            assert url.hostname=='127.0.0.1'
            conn=http.client.HTTPConnection(url.hostname,url.port,timeout=4)
            conn.request('GET',url.path,headers={'Range':header} if header else {})
            res=conn.getresponse()
            data=res.read()
            conn.close()
            return res.status,data
        try:
            plan=call('playlist',content='#EXTM3U\n#EXTINF:3,\na.ts\n#EXTINF:3,\nb.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:3,\nc.ts\n#EXT-X-ENDLIST\n')
            url=call('previewOpen',plan=plan)['url']
            status,body=read(url)
            assert status==200 and b'#EXT-X-DISCONTINUITY' in body and b'c.ts' not in body
            assert read(url.replace(token,'bad'))[0]==404
            assert call('previewNext')['index']==0
            waiting=pool.submit(read,url.replace('index.m3u8','p2.ts'))
            time.sleep(.15)
            assert not waiting.done()
            for index,want in ((0,2),(2,1),(1,-1)):
                (folder/f'{task}.{index}').write_bytes(f'piece{index}'.encode())
                got=call('previewNext',done=index)
                assert got['index']==want,(index,want,got)
            assert waiting.result()==(200,b'piece2')
            assert read(url.replace('index.m3u8','p0.ts'))==(200,b'piece0')
            call('previewClose')
            # Encrypted TS: the player can still re-read a cached piece after
            # merge has removed transient key files.
            secret=bytes(range(16))
            playlist={'parts':[dict(sequence=1, duration=4000, key='fixture', iv='1')]}
            url=call('previewOpen',plan=playlist)['url']
            assert call('previewNext')['index']==0
            target=folder/(task+'.0')
            keyfile=folder/(task+'.0.key')
            keyfile.write_bytes(secret)
            target.write_bytes(subprocess.check_output(['openssl','enc','-aes-128-cbc','-K',secret.hex(),
                '-iv','0'*31+'1'],input=b'preview-body'))
            assert call('previewNext',done=0)['index']==-1
            keyfile.unlink()
            assert read(url.replace('index.m3u8','p0.ts'))==(200,b'preview-body')
            call('previewClose')
            block=1024*1024
            url=call('previewOpen',length=block*2+3,ext='mp4')['url']
            assert call('previewNext')['index']==0
            waiting=pool.submit(read,url,'bytes=-3')
            time.sleep(.15)
            for index,want in ((0,2),(2,1),(1,-1)):
                (folder/f'{task}.block').write_bytes(bytes([index])*(3 if index==2 else block))
                got=call('previewNext',done=index)
                assert got['index']==want,(index,want,got)
            assert waiting.result()==(206,b'\x02'*3)
            assert read(url,'bytes=1048574-1048577')==(206,b'\x00\x00\x01\x01')
            assert read(url,'bytes=4000000-')[0]==416
            assert read(url)[1]==(folder/task).read_bytes()
            call('previewClose')
            options = dict(length=block*2+3, ext='mp4', source='https://example.org/test.mp4', validator='v1')
            call('previewOpen',**options)
            assert call('previewNext')['index']==0
            (folder/f'{task}.block').write_bytes(b'a'*block)
            assert call('previewNext',done=0)['cached']==block
            call('previewClose')
            url=call('previewOpen',**options)['url']
            assert call('previewNext')['index']==1
            assert read(url,'bytes=0-1')==(206,b'aa')
            call('previewClose')
            call('previewOpen',**dict(options,validator='v2'))
            assert call('previewNext')['index']==0
            assert (folder/task).stat().st_size==0
            call('previewClose')
            print('Loopback HLS, seek priority, reuse, range assembly and session isolation passed')
        finally:
            proc.stdin.close()
            proc.wait(timeout=5)
if __name__=='__main__':
    run()
