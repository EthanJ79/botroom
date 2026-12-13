"""Explicit private-LAN HTTPS endpoint for the Android app. No web UI or CORS."""
import argparse
import datetime as dt
import hashlib
import ipaddress
from pathlib import Path
import ssl
from tempfile import TemporaryDirectory

from botroom import Room, serve

PRIVATE = tuple(ipaddress.ip_network(n) for n in ("10.0.0.0/8","172.16.0.0/12","192.168.0.0/16"))

def mobile_address(value):
    host = ipaddress.IPv4Address(value)
    if not any(host in n for n in PRIVATE):
        raise ValueError("Enter a private IPv4 address of this Windows PC.")
    return str(host)

def tls_identity(host, folder):
    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.x509.oid import NameOID
    key = ec.generate_private_key(ec.SECP256R1())
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Botroom local")])
    now = dt.datetime.now(dt.timezone.utc)
    crt = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
           .public_key(key.public_key()).serial_number(x509.random_serial_number())
           .not_valid_before(now-dt.timedelta(hours=1)).not_valid_after(now+dt.timedelta(days=7))
           .add_extension(x509.SubjectAlternativeName([x509.IPAddress(ipaddress.IPv4Address(host))]), critical=False)
           .add_extension(x509.BasicConstraints(ca=False,path_length=None),critical=True)
           .sign(key, hashes.SHA256()))
    pem = crt.public_bytes(serialization.Encoding.PEM)
    certfile,keyfile = folder/"cert.pem",folder/"key.pem"
    certfile.write_bytes(pem)
    keyfile.write_bytes(key.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.NoEncryption()))
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(certfile,keyfile)
    certfile.unlink()
    keyfile.unlink()
    return context,hashlib.sha256(crt.public_bytes(serialization.Encoding.DER)).hexdigest(),pem.decode("ascii")

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("ip",type=mobile_address)
    p.add_argument("--port",type=int,default=8767)
    p.add_argument("--db",type=Path,default=Path.home()/".botroom"/"room.sqlite")
    a=p.parse_args()
    if not a.db.is_file():
        p.error("Create the owner and participants in botroom.py first.")
    with TemporaryDirectory(prefix="botroom-tls-") as tmp:
        context,pin,_=tls_identity(a.ip,Path(tmp))
        def started(server):
            print(f"Address: https://{a.ip}:{server.server_address[1]}",flush=True)
            print(f"Fingerprint: {pin}",flush=True)
        try:
            serve(Room(a.db),a.port,bind=a.ip,tls=context,on_start=started)
        except KeyboardInterrupt:
            pass

if __name__=="__main__":
    main()
