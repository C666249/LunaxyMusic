import hashlib,json,os,re
from pathlib import Path
p=Path('deliver')
badging=(p/'manifest.txt').read_text()
signer=(p/'signer.txt').read_text()
m=re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",badging)
assert m and m[1]=='com.xingyu.music.lab'
code=int(m[2]);name=m[3]
assert code>=140203 and re.fullmatch(r'140-lab\.\d+',name) and code==140200+int(name.rsplit('.',1)[1])
assert "application-label:'Lunaxy Lab'" in badging
certs=re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})',signer)
assert len(certs)==1 and certs[0].lower()==os.environ['LAB_CERT_SHA256'].lower(),'Lab signer pin mismatch'
assert os.environ['GITHUB_REF']=='refs/heads/lab'
assert os.environ['GITHUB_REPOSITORY'].lower()=='c666249/lunaxymusic'
commit=os.environ['GITHUB_SHA'];assert re.fullmatch(r'[0-9a-f]{40}',commit)
apk=p/f'LunaxyMusic-Lab-{code}.apk';(p/'lab-signed.apk').rename(apk)
with apk.open('rb') as fh:sha=hashlib.file_digest(fh,'sha256').hexdigest()
data=dict(channel='lab',sourceBranch='lab',sourceCommit=commit,packageName=m[1],versionCode=code,versionName=name,certificateSha256=certs[0].lower(),sha256=sha,sizeBytes=apk.stat().st_size,apkUrl=f'https://github.com/C666249/LunaxyMusic/releases/download/lunaxy-lab-{code}/{apk.name}')
(p/'lab-update.json').write_text(json.dumps(data,indent=2)+'\n')
(p/(apk.name+'.sha256')).write_text(sha+'  '+apk.name+'\n')
