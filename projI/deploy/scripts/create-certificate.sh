#!/bin/bash
# Creates the TLS certificate of the deployed platform, on the VM, in projI/deploy/certs (never in Git):
#   ca.crt       the JoyRide certificate authority: import it in a browser to trust the platform without warnings
#   ca.key       its key: stays on the VM, readable only by the deploy account
#   joyride.crt  the server's certificate, signed by the CA, for the given host name
#   joyride.key  its key
# The CA may only sign certificates for that host name (name constraints), so importing it in a browser trusts nothing
# else. Running it again keeps the CA (browsers that imported it keep trusting the platform) and renews the server's
# certificate. Replace joyride.crt and joyride.key with a certificate from the University to drop the CA altogether.
#
# Usage: scripts/create-certificate.sh deti-tqs-11.ua.pt
set -euo pipefail

host=${1:?usage: $0 <host name, e.g. deti-tqs-11.ua.pt>}
dir="$(cd "$(dirname "$0")/.." && pwd)/certs"
mkdir -p "${dir}"
chmod 700 "${dir}"
cd "${dir}"
umask 077

if [ ! -f ca.key ]; then
    openssl req -x509 -newkey rsa:4096 -sha256 -days 1825 -nodes \
        -keyout ca.key -out ca.crt -subj "/O=JoyRide/CN=JoyRide CA (${host})" \
        -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
        -addext "keyUsage=critical,keyCertSign,cRLSign" \
        -addext "nameConstraints=critical,permitted;DNS:${host}"
    echo "Certificate authority created: ${dir}/ca.crt"
fi

openssl req -newkey rsa:2048 -sha256 -nodes -keyout joyride.key -out joyride.csr -subj "/CN=${host}"
openssl x509 -req -in joyride.csr -CA ca.crt -CAkey ca.key -CAcreateserial -out joyride.crt -days 397 -sha256 \
    -extfile <(printf 'subjectAltName=DNS:%s\nbasicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\n' "${host}")
rm -f joyride.csr
# The certificates are public; the keys stay readable only by this account (nginx's master process reads them as root)
chmod 644 ca.crt joyride.crt

echo "Server certificate for ${host} created: ${dir}/joyride.crt (valid 397 days)"
openssl x509 -in joyride.crt -noout -subject -enddate
