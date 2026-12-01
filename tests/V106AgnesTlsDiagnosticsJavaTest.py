"""Execute the production TLS diagnostics class under javac, without trusting invalid certificates."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[1]
target=root/'app/src/main/java/com/xingyu/music/agent/AgentTlsDiagnostics.java'
code='''import com.xingyu.music.agent.AgentTlsDiagnostics;
public class CheckTls106 {
 static void check(boolean v, String desc){if(!v)throw new AssertionError(desc);}
 public static void main(String[] args) throws Exception {
  Throwable target = new java.security.cert.CertPathValidatorException("Trust anchor for certification path not found.");
  Throwable wrapped = new javax.net.ssl.SSLHandshakeException("Handshake failed");
  wrapped.initCause(target);
  check(AgentTlsDiagnostics.isCertificateTrustFailure(wrapped),"wrapped cert failure");
  check(AgentTlsDiagnostics.isCertificateTrustFailure(new Exception("java.security.cert.CertPathValidatorException: Trust anchor for certification path not found.")),"log message");
  check(!AgentTlsDiagnostics.isCertificateTrustFailure(new java.net.SocketTimeoutException("timed out")),"do not confuse timeout");
  check(!AgentTlsDiagnostics.isCertificateTrustFailure(new Exception("HTTP 401")),"do not confuse API key issue");
  String advice=AgentTlsDiagnostics.userMessage(wrapped);
  check(advice.contains("VPN") && advice.contains("备用线路") && advice.contains("证书"),"actionable safe advice");
  check(AgentTlsDiagnostics.userMessage(new Exception("HTTP 401"))==null,"no false positives");
  System.out.println("PASS V106 TLS diagnostics: 6 checks");
 }
}
'''
with tempfile.TemporaryDirectory(prefix='lunaxy-tls106-') as d:
    f=Path(d)/'CheckTls106.java';f.write_text(code, encoding='utf-8')
    cmd=['javac','-encoding','UTF-8','-d',d,str(f),str(target)]
    p=subprocess.run(cmd,capture_output=True,text=True,timeout=20)
    assert p.returncode==0,p.stderr
    p=subprocess.run(['java','-cp',d,'CheckTls106'],capture_output=True,text=True,timeout=10)
    assert p.returncode==0,p.stderr
    print(p.stdout.strip())
assert 'setDefaultSSLSocketFactory' not in target.read_text()
assert 'HostnameVerifier' not in target.read_text()
main=(root/'app/src/main/java/com/xingyu/music/MainActivity.java').read_text()
assert 'AgentTlsDiagnostics.userMessage' in main
assert 'https://apihub.agnes-ai.cn/v1' in main
assert '保存并测试连接' in main
print('PASS V106 TLS UI routing: explicit alternate, strict certificate validation')
