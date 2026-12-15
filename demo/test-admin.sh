#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=build/admin-integration
mkdir -p "$work/classes"
find shared/src/main/java server/src/main/java agent/src/main/java admin/src/main/java -name '*.java' > "$work/sources"
javac --release 21 -d "$work/classes" @"$work/sources"
jar --create --file "$work/trafficjam-admin.jar" --main-class net.stoppedwumm.trfj.admin.Main -C "$work/classes" net/stoppedwumm/trfj/admin -C "$work/classes" net/stoppedwumm/trfj/shared
rm -f "$work/admin.p12" "$work/trust.p12" "$work/admin.crt"
keytool -genkeypair -alias admin -keyalg RSA -keysize 2048 -validity 2 -storetype PKCS12 -keystore "$work/admin.p12" -storepass test-keystore-pass -dname CN=localhost -ext SAN=dns:localhost,ip:127.0.0.1
keytool -exportcert -alias admin -keystore "$work/admin.p12" -storepass test-keystore-pass -rfc -file "$work/admin.crt"
keytool -importcert -noprompt -alias admin -file "$work/admin.crt" -storetype PKCS12 -keystore "$work/trust.p12" -storepass test-keystore-pass
export TRAFFICJAM_TOKEN=test-agent-token-long
export TRAFFICJAM_ADMIN_PASSWORD=test-admin-password
export TRAFFICJAM_ADMIN_KEYSTORE="$work/admin.p12"
export TRAFFICJAM_ADMIN_KEYSTORE_PASSWORD=test-keystore-pass
export TRAFFICJAM_PORT=18080 TRAFFICJAM_CONTROL_PORT=19090
pids=()
cleanup() {
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  wait || true
}
trap cleanup EXIT
NODE_ID=node-test python3 demo/backend.py > "$work/backend.log" 2>&1 & pids+=("$!")
java -cp "$work/classes" net.stoppedwumm.trfj.Server > "$work/server.log" 2>&1 & pids+=("$!")
TRAFFICJAM_COORDINATOR_HOST=127.0.0.1 TRAFFICJAM_NODE_ID=node-test TRAFFICJAM_BACKEND_PORT=8081 TRAFFICJAM_HEARTBEAT_SECONDS=1 java -cp "$work/classes" net.stoppedwumm.trfj.agent.Main > "$work/agent.log" 2>&1 & pids+=("$!")
admin() {
  java -Djavax.net.ssl.trustStore="$work/trust.p12" -Djavax.net.ssl.trustStorePassword=test-keystore-pass -jar "$work/trafficjam-admin.jar" localhost 18080 --command "$@"
}
for i in $(seq 1 30); do
  if curl -fsS --max-time 2 http://127.0.0.1:18080/ > "$work/http.json" 2>/dev/null; then break; fi
  sleep 1
done
grep -q node-test "$work/http.json"
admin status | grep -q node-test
admin stats | grep -Eq 'Successful backend connections: [1-9]'
if TRAFFICJAM_ADMIN_PASSWORD=incorrect-password admin status; then
  echo "Wrong password accepted" >&2; exit 1
fi
admin set algorithm round-robin | grep -q 'algorithm=round-robin'
admin drain node-test | grep -q DRAINED
if curl -fsS --max-time 2 http://127.0.0.1:18080/; then
  echo "Drained node still accepted traffic" >&2; exit 1
fi
admin enable node-test | grep -q REGISTERED
curl -fsS --max-time 2 http://127.0.0.1:18080/ | grep -q node-test
admin set paused true | grep -q paused=true
if curl -fsS --max-time 2 http://127.0.0.1:18080/; then exit 1; fi
admin set paused false | grep -q paused=false
curl -fsS --max-time 2 http://127.0.0.1:18080/ | grep -q node-test
echo "PASS: TLS management, HTTP coexistence, authentication, statistics, settings, drain and pause"
