// Build one artifact, deploy to DC, then sync it to the inactive DR standby.
// Repo: https://git.dnt.group/dev/manage-wifi/source-code/backend.git
// Jenkins Credentials: 'dc-vm-ssh-wifi' and 'dr-vm-ssh-wifi'.
// Preload the DR jump-host key on Jenkins and dr-app-01's key for the wifidr account.
pipeline {
    agent any

    environment {
        DOCKER_IMAGE    = 'kiakitakk/manage-wifi-backend'
        IMAGE_TAG       = 'sit'
        DEPLOYMENT_NAME = 'manage-wifi-backend'
        NAMESPACE       = 'manage-wifi'
        DOCKER_CLIENT_TIMEOUT = '300'

        // Cấu hình Deploy DC (.246 -> VM dc-app-01, dc-db-01)
        DC_JUMP_HOST    = '192.168.1.246'
        DC_JUMP_PORT    = '5505'
        DC_JUMP_USER    = 'amz'
        DC_APP_HOST     = '192.168.131.20'
        DC_DB_HOST      = '192.168.132.20'
        DC_DB_NAME      = 'wifi_haiphong_prod'
        DC_PUBLIC_URL   = 'https://wifi-haiphong-uat.duckdns.org'

        // DR KVM host and standby application VM
        DR_JUMP_HOST    = '118.70.117.152'
        DR_JUMP_PORT    = '5502'
        DR_APP_HOST     = '192.168.231.20'

        /* --- Tạm comment cấu hình GitOps server Dev ---
        GITOPS_CRED_ID  = 'gitlab-token'
        GITOPS_REPO     = 'git.dnt.group/k8s/k8s-gitops.git'
        GITOPS_BRANCH   = 'main'
        KUSTOMIZE_FILE  = 'apps/manage-wifi/backend/overlays/sit/kustomization.yaml'
        */
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                echo "DC build #${BUILD_NUMBER} → ${DC_JUMP_HOST} -> ${DC_APP_HOST}"
            }
        }

        stage('Build JAR for DC') {
            steps {
                retry(2) {
                    sh """
                        export DOCKER_BUILDKIT=0
                        docker build --pull=false --target builder \
                            -t ${DOCKER_IMAGE}:dc-builder-${BUILD_NUMBER} \
                            .
                        rm -rf dc-out && mkdir -p dc-out
                        CID=\$(docker create ${DOCKER_IMAGE}:dc-builder-${BUILD_NUMBER})
                        docker cp "\$CID:/build/target/wifi-captive-backend-1.0.0-SNAPSHOT.jar" dc-out/app.jar
                        docker rm "\$CID"
                        ls -lh dc-out/app.jar
                    """
                }
            }
        }

        stage('Deploy to DC (.246)') {
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'dc-vm-ssh-wifi',
                    usernameVariable: 'VM_USER',
                    passwordVariable: 'VM_PASS'
                )]) {
                    sh '''
                        set -eu
                        REMOTE_TMP_JAR="/tmp/dc_be_${BUILD_NUMBER}.jar"
                        scp -P "${DC_JUMP_PORT}" -o BatchMode=yes -o StrictHostKeyChecking=no \
                            dc-out/app.jar "${DC_JUMP_USER}@${DC_JUMP_HOST}:${REMOTE_TMP_JAR}"

                        export B64_PW
                        B64_PW=$(printf '%s' "$VM_PASS" | base64 | tr -d '\\n')

                        cat <<'PYEOF' | awk '{ gsub(/__B64PW__/, ENVIRON["B64_PW"]); gsub(/__VMUSER__/, ENVIRON["VM_USER"]); gsub(/__BUILD__/, ENVIRON["BUILD_NUMBER"]); gsub(/__TMPJAR__/, "'"${REMOTE_TMP_JAR}"'"); gsub(/__DBHOST__/, ENVIRON["DC_DB_HOST"]); gsub(/__DBNAME__/, ENVIRON["DC_DB_NAME"]); gsub(/__APPHOST__/, ENVIRON["DC_APP_HOST"]); print }' | ssh -T -p "${DC_JUMP_PORT}" -o BatchMode=yes -o StrictHostKeyChecking=no "${DC_JUMP_USER}@${DC_JUMP_HOST}" "python3 -"
import base64, os, subprocess, sys, tempfile

b64_pw = "__B64PW__"
pw = base64.b64decode(b64_pw).decode("utf-8")
vm_user = "__VMUSER__"
build_num = "__BUILD__"
jump_jar = "__TMPJAR__"
db_host = "__DBHOST__"
db_name = "__DBNAME__"
app_host = "__APPHOST__"

fd, ap = tempfile.mkstemp(prefix="dc_ap_", suffix=".sh")
os.write(fd, b'#!/bin/sh\\nprintf "%s\\n" "$DC_ASKPASS_PW"\\n')
os.close(fd)
os.chmod(ap, 0o700)
env = os.environ.copy()
env.update({"DC_ASKPASS_PW": pw, "SSH_ASKPASS": ap, "SSH_ASKPASS_REQUIRE": "force", "DISPLAY": "none"})

def run_vm_ssh(host, script):
    remote_entry = (
        "IFS= read -r _B && _AP=$(mktemp) && "
        "trap 'rm -f \\"$_AP\\"' EXIT && chmod 700 \\"$_AP\\" && "
        "printf '#!/bin/sh\\\\nprintf %%s \\"%s\\" | base64 -d\\\\n' \\"$_B\\" > \\"$_AP\\" && "
        "SUDO_ASKPASS=\\"$_AP\\" sudo -A bash -s"
    )
    res = subprocess.run(
        ["ssh", "-T", "-o", "StrictHostKeyChecking=no", "-o", "ConnectTimeout=10", f"{vm_user}@{host}", remote_entry],
        input=(b64_pw + "\\n" + script + "\\n").encode("utf-8"),
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env, timeout=240
    )
    sys.stdout.buffer.write(res.stdout)
    if res.returncode != 0:
        raise SystemExit(res.returncode)

try:
    print("==> Backup PostgreSQL tren dc-db-01")
    dump_file = f"/var/backups/postgresql/{db_name}_before_jenkins_{build_num}.dump"
    run_vm_ssh(db_host, f"set -e\\nmkdir -p /var/backups/postgresql\\nsudo -u postgres pg_dump -Fc {db_name} -f {dump_file}\\nls -lh {dump_file}")

    print("==> Copy JAR sang dc-app-01")
    remote_vm_jar = f"/tmp/wifi-captive-backend-jenkins-{build_num}.jar"
    r_scp = subprocess.run(
        ["scp", "-o", "StrictHostKeyChecking=no", "-o", "ConnectTimeout=10", jump_jar, f"{vm_user}@{app_host}:{remote_vm_jar}"],
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env, timeout=300
    )
    sys.stdout.buffer.write(r_scp.stdout)
    if r_scp.returncode != 0:
        raise SystemExit(r_scp.returncode)

    print("==> Restart wifi-backend.service tren dc-app-01")
    app_script = f"""set -e
install -d -m 755 /etc/systemd/system/wifi-backend.service.d
cat > /etc/systemd/system/wifi-backend.service.d/20-deployment-site.conf <<'EOF'
[Service]
Environment=WIFI_DEPLOYMENT_SITE=DC
EOF
systemctl daemon-reload
cp /opt/wifi-portal/wifi-captive-backend-1.0.0-SNAPSHOT.jar /opt/wifi-portal/wifi-captive-backend-1.0.0-SNAPSHOT.jar.bak-jenkins-{build_num}
systemctl stop wifi-backend.service
mv {remote_vm_jar} /opt/wifi-portal/wifi-captive-backend-1.0.0-SNAPSHOT.jar
chown www-data:www-data /opt/wifi-portal/wifi-captive-backend-1.0.0-SNAPSHOT.jar
chmod 644 /opt/wifi-portal/wifi-captive-backend-1.0.0-SNAPSHOT.jar
systemctl start wifi-backend.service
for i in $(seq 1 45); do
  code=$(curl -s -o /dev/null -w '%{{http_code}}' http://127.0.0.1:8081/actuator/health || true)
  if [ "$code" = "200" ]; then
    echo "BACKEND_HEALTH_OK_AT_${{i}}x2s"
    curl -s http://127.0.0.1:8081/actuator/health
    exit 0
  fi
  sleep 2
done
echo "BACKEND_HEALTH_TIMEOUT"
journalctl -u wifi-backend -n 50 --no-pager
exit 1
"""
    run_vm_ssh(app_host, app_script)
finally:
    for p in (ap, jump_jar):
        try:
            if os.path.exists(p):
                os.remove(p)
        except OSError:
            pass
PYEOF
                        curl -fsS "${DC_PUBLIC_URL}/api/portal/init" >/dev/null
                        echo "DC_PUBLIC_API_OK"
                    '''
                }
            }
        }

        stage('Sync artifact to DR standby') {
            steps {
                catchError(
                    buildResult: 'SUCCESS',
                    stageResult: 'UNSTABLE',
                    message: 'DR standby sync failed; DC deployment remains successful'
                ) {
                    withCredentials([usernamePassword(
                        credentialsId: 'dr-vm-ssh-wifi',
                        usernameVariable: 'DR_USER',
                        passwordVariable: 'DR_PASS'
                    )]) {
                        sh '''
                            set -eu
                            export DR_B64_PW
                            DR_B64_PW=$(printf '%s' "$DR_PASS" | base64 | tr -d '\\n')

                            cat <<'PYEOF' | awk '{
                                gsub(/__DR_B64_PW__/, ENVIRON["DR_B64_PW"]);
                                gsub(/__DRUSER__/, ENVIRON["DR_USER"]);
                                gsub(/__DRHOST__/, ENVIRON["DR_JUMP_HOST"]);
                                gsub(/__DRPORT__/, ENVIRON["DR_JUMP_PORT"]);
                                gsub(/__DRAPP__/, ENVIRON["DR_APP_HOST"]);
                                gsub(/__BUILD__/, ENVIRON["BUILD_NUMBER"]);
                                print
                            }' | python3 -
import base64, hashlib, os, subprocess, sys, tempfile

password = base64.b64decode("__DR_B64_PW__").decode("utf-8")
dr_user = "__DRUSER__"
dr_host = "__DRHOST__"
dr_port = "__DRPORT__"
dr_app = "__DRAPP__"
build_num = "__BUILD__"
host_jar = f"/tmp/dr_be_{build_num}.jar"
app_jar = f"/tmp/wifi-backend-jenkins-{build_num}.jar"

fd, askpass = tempfile.mkstemp(prefix="dr_askpass_")
os.write(fd, b'#!/bin/sh\\nprintf "%s\\n" "$DR_ASKPASS_PW"\\n')
os.close(fd)
os.chmod(askpass, 0o700)
env = os.environ.copy()
env.update({
    "DR_ASKPASS_PW": password,
    "SSH_ASKPASS": askpass,
    "SSH_ASKPASS_REQUIRE": "force",
    "DISPLAY": "none",
})

def run(command, *, input_data=None, check=True):
    result = subprocess.run(
        command, input=input_data, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, env=env, timeout=300
    )
    sys.stdout.buffer.write(result.stdout)
    if check and result.returncode:
        raise SystemExit(result.returncode)
    return result

def ssh_options():
    return [
        "-o", "StrictHostKeyChecking=no",
        "-o", "ConnectTimeout=10",
        "-o", "PreferredAuthentications=password,keyboard-interactive",
        "-o", "PubkeyAuthentication=no",
    ]

try:
    source_hash = hashlib.sha256()
    with open("dc-out/app.jar", "rb") as artifact:
        for chunk in iter(lambda: artifact.read(1024 * 1024), b""):
            source_hash.update(chunk)
    expected_hash = source_hash.hexdigest()
    target = f"{dr_user}@{dr_host}"
    options = ssh_options()

    run([
        "scp", "-P", dr_port, *options,
        "dc-out/app.jar", f"{target}:{host_jar}"
    ])

    remote_program = r"""import os, re, subprocess, sys

password = os.environ["DR_SUDO_PW"]
app_host = "__DRAPP__"
host_jar = "__HOSTJAR__"
app_jar = "__APPJAR__"
build_num = "__BUILD__"
expected_hash = "__EXPECTED_HASH__"
marker = "/opt/wifi-dr-kvm/.dr_active"

def run(command, *, input_data=None, check=True):
    result = subprocess.run(
        command, input=input_data, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, timeout=240
    )
    sys.stdout.buffer.write(result.stdout)
    if check and result.returncode:
        raise SystemExit(result.returncode)
    return result

if os.path.exists(marker):
    raise SystemExit("DR is marked active; refusing standby artifact update")

ssh = [
    "ssh", "-T", "-o", "BatchMode=yes",
    "-o", "StrictHostKeyChecking=no", "-o", "ConnectTimeout=10",
    f"amz@{app_host}"
]
probe = run(ssh + [
    "if systemctl is-active --quiet wifi-backend.service; then "
    "echo 'DR backend is active; refusing artifact update'; exit 20; fi; "
    "sha256sum /opt/wifi-portal/wifi-captive-backend-1.0.0-SNAPSHOT.jar"
], check=False)
if probe.returncode:
    raise SystemExit(probe.returncode)

current_hash = next(
    (token for token in probe.stdout.decode("utf-8", errors="replace").split()
     if re.fullmatch(r"[0-9a-f]{64}", token)),
    None
)
if current_hash == expected_hash:
    print("DR_STANDBY_ARTIFACT_ALREADY_MATCHES sha256=" + expected_hash)
    raise SystemExit(0)

copy = run([
    "scp", "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=no",
    "-o", "ConnectTimeout=10", host_jar, f"amz@{app_host}:{app_jar}"
], check=False)
if copy.returncode:
    raise SystemExit(copy.returncode)

guest_script = "\\n".join([
    "set -eu",
    f"jar={app_jar}",
    "dest=/opt/wifi-portal/wifi-captive-backend-1.0.0-SNAPSHOT.jar",
    f'backup="${{dest}}.bak-jenkins-{build_num}"',
    "if systemctl is-active --quiet wifi-backend.service; then",
    '  echo "DR backend became active; refusing artifact replacement"',
    "  exit 20",
    "fi",
    'test -f "$jar"',
    'if [ ! -e "$backup" ]; then cp -a "$dest" "$backup"; fi',
    'install -o www-data -g www-data -m 0644 "$jar" "${dest}.new-' + build_num + '"',
    'mv -f "${dest}.new-' + build_num + '" "$dest"',
    'actual=$(sha256sum "$dest" | awk \\'{print $1}\\')',
    f'test "$actual" = "{expected_hash}"',
    "if systemctl is-active --quiet wifi-backend.service; then",
    '  echo "DR backend became active during artifact sync"',
    "  exit 21",
    "fi",
    'rm -f "$jar"',
    'echo "DR_STANDBY_ARTIFACT_SYNCED sha256=$actual"',
    "",
])

run(
    ssh + ["sudo -S -p '' bash -s"],
    input_data=(password + "\\n" + guest_script).encode("utf-8")
)

if os.path.exists(marker):
    raise SystemExit("DR failover began during artifact sync; inspect before failover")
"""
    remote_program = remote_program.replace("__DRAPP__", dr_app)
    remote_program = remote_program.replace("__HOSTJAR__", host_jar)
    remote_program = remote_program.replace("__APPJAR__", app_jar)
    remote_program = remote_program.replace("__BUILD__", build_num)
    remote_program = remote_program.replace("__EXPECTED_HASH__", expected_hash)

    remote_command = "IFS= read -r DR_SUDO_PW; export DR_SUDO_PW; exec python3 -"
    try:
        run(
            ["ssh", "-T", "-p", dr_port, *options, target, remote_command],
            input_data=(password + "\\n" + remote_program).encode("utf-8")
        )
    finally:
        run(
            ["ssh", "-T", "-p", dr_port, *options, target, "rm -f -- " + host_jar],
            check=False
        )
finally:
    os.remove(askpass)
PYEOF
                        '''
                    }
                }
            }
        }

        /* --- TẠM THỜI COMMENT LUỒNG ĐẨY LÊN SERVER DEV (Docker Hub + GitOps/ArgoCD) ---
        stage('Build Docker Image') {
            steps {
                retry(3) {
                    sh """
                        export DOCKER_BUILDKIT=0
                        docker build --pull=false \
                            -t ${DOCKER_IMAGE}:${IMAGE_TAG}-\${BUILD_NUMBER} \
                            -t ${DOCKER_IMAGE}:${IMAGE_TAG}-latest \
                            .
                    """
                }
            }
        }

        stage('Push to Registry') {
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'docker-hub-kiakitakk',
                    usernameVariable: 'DOCKER_USER',
                    passwordVariable: 'DOCKER_PASS'
                )]) {
                    sh """
                        echo "\$DOCKER_PASS" | docker login -u "\$DOCKER_USER" --password-stdin
                        docker push ${DOCKER_IMAGE}:${IMAGE_TAG}-\${BUILD_NUMBER}
                        docker push ${DOCKER_IMAGE}:${IMAGE_TAG}-latest
                    """
                }
            }
        }

        stage('Update GitOps') {
            steps {
                withCredentials([usernamePassword(
                    credentialsId: GITOPS_CRED_ID,
                    usernameVariable: 'GIT_USER',
                    passwordVariable: 'GIT_TOKEN'
                )]) {
                    sh """
                        rm -rf gitops-tmp
                        AUTH=\$(printf '%s:%s' "\$GIT_USER" "\$GIT_TOKEN" | base64 | tr -d '\\n')
                        git -c http.extraheader="Authorization: Basic \$AUTH" clone https://${GITOPS_REPO} gitops-tmp
                        cd gitops-tmp

                        sed -i 's|newTag:.*|newTag: "${IMAGE_TAG}-${BUILD_NUMBER}"|' ${KUSTOMIZE_FILE}

                        git config user.email "jenkins@phuchoangmai.xyz"
                        git config user.name "Jenkins CI"
                        git add ${KUSTOMIZE_FILE}
                        git diff --cached --quiet || git commit -m "ci: update ${DEPLOYMENT_NAME} to ${IMAGE_TAG}-${BUILD_NUMBER}"
                        git -c http.extraheader="Authorization: Basic \$AUTH" pull --rebase origin ${GITOPS_BRANCH}
                        git -c http.extraheader="Authorization: Basic \$AUTH" push origin ${GITOPS_BRANCH}

                        cd ..
                        rm -rf gitops-tmp
                    """
                }
            }
        }
        --- HẾT PHẦN COMMENT SERVER DEV --- */
    }

    post {
        success {
            echo "✅ DC deploy completed; DR standby sync stage finished: build #${BUILD_NUMBER}"
        }
        failure {
            echo "❌ Build/deploy DC thất bại! Xem log ở trên."
        }
        always {
            sh "rm -rf dc-out && docker rmi ${DOCKER_IMAGE}:dc-builder-${BUILD_NUMBER} || true"
        }
    }
}
