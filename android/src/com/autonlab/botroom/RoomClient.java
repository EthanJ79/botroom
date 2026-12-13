package com.autonlab.botroom;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

final class RoomClient {
    private final URI endpoint;
    private final String token;
    private final SSLContext tls;

    RoomClient(String address, String fingerprint, String token) throws GeneralSecurityException {
        URI server=URI.create(address.trim());
        if (!"https".equals(server.getScheme()) || !privateAddress(server.getHost()) ||
                server.getPort()<1024 || server.getPort()>65535 || server.getUserInfo()!=null ||
                server.getFragment()!=null || server.getQuery()!=null ||
                !("".equals(server.getPath()) || "/".equals(server.getPath()))) {
            throw new IllegalArgumentException("Windows에서 나온 https://사설IP:포트 주소를 입력하세요.");
        }
        if (!token.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Windows의 owner 토큰을 입력하세요.");
        }
        this.token=token;
        endpoint=server.resolve("/room");
        byte[] pin=decodePin(fingerprint);
        tls=SSLContext.getInstance("TLS");
        tls.init(null,new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] chain,String auth) throws CertificateException {
                throw new CertificateException("Client certificates are not accepted.");
            }
            public void checkServerTrusted(X509Certificate[] chain,String auth) throws CertificateException {
                if (chain==null || chain.length!=1) throw new CertificateException("Expected one Botroom certificate.");
                chain[0].checkValidity();
                try {
                    byte[] got=MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
                    if (!MessageDigest.isEqual(pin,got)) throw new CertificateException("Botroom certificate fingerprint mismatch.");
                } catch (GeneralSecurityException e) {
                    throw new CertificateException(e);
                }
            }
        }},null);
    }

    static boolean privateAddress(String host) {
        if (host==null || !host.matches("(0|[1-9][0-9]{0,2})(\\.(0|[1-9][0-9]{0,2})){3}")) return false;
        String[] s=host.split("\\.");
        for(String item:s) if(Integer.parseInt(item)>255) return false;
        int a=Integer.parseInt(s[0]), b=Integer.parseInt(s[1]);
        return a==10 || (a==172 && b>=16 && b<=31) || (a==192 && b==168);
    }

    static byte[] decodePin(String input) {
        String hex=input.replace(":","").replaceAll("\\s","").toLowerCase(java.util.Locale.ROOT);
        if (!hex.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("64자리 인증서 지문을 입력하세요.");
        byte[] pin=new byte[32];
        for(int i=0;i<32;i++) pin[i]=(byte)Integer.parseInt(hex.substring(2*i,2*i+2),16);
        return pin;
    }

    String post(String payload) throws IOException {
        HttpsURLConnection conn=(HttpsURLConnection)endpoint.toURL().openConnection(Proxy.NO_PROXY);
        try {
            conn.setSSLSocketFactory(tls.getSocketFactory()); // Default hostname verification remains on.
            conn.setInstanceFollowRedirects(false);
            conn.setDoOutput(true);
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(6500);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type","application/json");
            conn.setRequestProperty("Authorization","Bearer "+token);
            byte[] body=payload.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(body.length);
            try (java.io.OutputStream out=conn.getOutputStream()) { out.write(body); }
            int status=conn.getResponseCode();
            if (status==403) throw new IOException("토큰이 맞지 않거나 만료됐어요.");
            if (status!=200) throw new IOException("작업실 요청 실패 ("+status+").");
            try (InputStream in=conn.getInputStream(); ByteArrayOutputStream buffer=new ByteArrayOutputStream()) {
                byte[] bytes=new byte[4096];
                int read;
                while((read=in.read(bytes))!=-1) {
                    if(buffer.size()+read>6000000) throw new IOException("응답이 너무 큽니다.");
                    buffer.write(bytes,0,read);
                }
                return new String(buffer.toByteArray(),StandardCharsets.UTF_8);
            }
        } finally { conn.disconnect(); }
    }
}
