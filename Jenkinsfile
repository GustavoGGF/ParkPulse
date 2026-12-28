pipeline {
    agent any

    options {
        timestamps()
        disableConcurrentBuilds(abortPrevious: true)
        buildDiscarder(logRotator(numToKeepStr: '15'))
    }

    stages {
        stage('Checkout') {
            steps {
                script {
                    def scmVars = checkout scm
                    if (scmVars.GIT_COMMIT && scmVars.GIT_COMMIT == scmVars.GIT_PREVIOUS_SUCCESSFUL_COMMIT) {
                        env.SKIP_PIPELINE = 'true'
                        currentBuild.result = 'NOT_BUILT'
                        echo "⏭️ Commit ${scmVars.GIT_COMMIT} já foi validado com sucesso no build anterior. Pulando execução duplicada."
                    }
                }
            }
        }

        stage('Build & Test (Java 21 / Maven)') {
            when {
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                sh '''
                    set -eu
                    docker run --rm \
                        --volumes-from "$(hostname)" \
                        -v parkpulse-m2:/root/.m2 \
                        -w "${WORKSPACE}" \
                        maven:3.9-eclipse-temurin-21 \
                        mvn -B clean verify
                '''
            }
        }

        stage('SonarQube Analysis') {
            when {
                not { branch 'main' }
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                withCredentials([string(credentialsId: 'sonarqube-token', variable: 'SONAR_TOKEN')]) {
                    sh '''
                        rm -rf "${WORKSPACE}/.scannerwork"
                        mkdir -p "${WORKSPACE}/.scannerwork"
                        chmod 777 "${WORKSPACE}/.scannerwork"
                        docker run --rm \
                            --add-host=host.docker.internal:host-gateway \
                            --volumes-from "$(hostname)" \
                            -w "${WORKSPACE}" \
                            -e SONAR_HOST_URL="http://host.docker.internal:9000" \
                            -e SONAR_TOKEN="${SONAR_TOKEN}" \
                            sonarsource/sonar-scanner-cli:latest \
                            -Dsonar.working.directory=.scannerwork
                    '''

                    script {
                        def reportExit = sh(
                            returnStatus: true,
                            script: '''
                                docker run --rm \
                                    --add-host=host.docker.internal:host-gateway \
                                    --volumes-from "$(hostname)" \
                                    -w "${WORKSPACE}" \
                                    -e SONAR_HOST_URL="http://host.docker.internal:9000" \
                                    -e SONAR_TOKEN="${SONAR_TOKEN}" \
                                    -e SONAR_PROJECT_KEY="parkpulse" \
                                    python:3.12-alpine \
                                    python3 scripts/ci/sonarqube-report.py
                            '''
                        )

                        if (fileExists('sonarqube-summary.txt')) {
                            currentBuild.description = readFile('sonarqube-summary.txt').trim()
                        }

                        if (reportExit == 2) {
                            currentBuild.result = 'UNSTABLE'
                            echo '⚠️ SonarQube Quality Gate retornou ERROR. Build marcado como UNSTABLE.'
                        } else if (reportExit != 0) {
                            error("Falha ao coletar relatório do SonarQube (exit code ${reportExit}).")
                        }
                    }
                }
            }
        }

        stage('Snyk Security Scan') {
            when {
                not { branch 'main' }
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                withCredentials([string(credentialsId: 'snyk-token', variable: 'SNYK_TOKEN')]) {
                    sh '''
                        set -u
                        rm -f "${WORKSPACE}/snyk-maven.json" "${WORKSPACE}/snyk-code.json" "${WORKSPACE}/snyk-status.json"

                        docker run --rm --entrypoint sh --volumes-from "$(hostname)" -v parkpulse-m2:/root/.m2 -w "${WORKSPACE}" -e WORKSPACE="${WORKSPACE}" -e SNYK_TOKEN="${SNYK_TOKEN}" snyk/snyk:maven-3-jdk-21 -c 'snyk test --json-file-output="${WORKSPACE}/snyk-maven.json" || true; snyk monitor || true'
                        docker run --rm --entrypoint sh --volumes-from "$(hostname)" -w "${WORKSPACE}" -e WORKSPACE="${WORKSPACE}" -e SNYK_TOKEN="${SNYK_TOKEN}" snyk/snyk:node -c 'snyk code test --json-file-output="${WORKSPACE}/snyk-code.json" || true'
                    '''

                    script {
                        def snykExit = sh(
                            returnStatus: true,
                            script: '''
                                docker run --rm --volumes-from "$(hostname)" -w "${WORKSPACE}" \
                                    python:3.12-alpine python3 scripts/ci/snyk-report.py
                            '''
                        )

                        if (fileExists('snyk-summary.txt')) {
                            def snykSummary = readFile('snyk-summary.txt').trim()
                            currentBuild.description = currentBuild.description
                                ? "${currentBuild.description} | ${snykSummary}"
                                : snykSummary
                        }

                        if (snykExit == 2) {
                            currentBuild.result = 'UNSTABLE'
                            echo '⚠️ Snyk encontrou vulnerabilidades High/Critical. Build marcado como UNSTABLE.'
                        } else if (snykExit != 0) {
                            error("Falha ao sincronizar relatório do Snyk (exit code ${snykExit}).")
                        }
                    }
                }
            }
        }

        stage('Trivy Security Scan') {
            when {
                not { branch 'main' }
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                script {
                    def trivyExit = sh(
                        returnStatus: true,
                        script: '''
                            docker run --rm \
                                --volumes-from "$(hostname)" \
                                -v parkpulse-m2:/root/.m2:ro \
                                -v trivy-cache:/root/.cache \
                                -w "${WORKSPACE}" \
                                aquasec/trivy:latest \
                                fs \
                                --offline-scan \
                                --scanners vuln,secret,misconfig \
                                --severity HIGH,CRITICAL \
                                --exit-code 2 \
                                --format json \
                                --output trivy-report.json \
                                .
                        '''
                    )

                    sh """
                        docker run --rm \
                            --volumes-from "\$(hostname)" \
                            -w "\${WORKSPACE}" \
                            -e TRIVY_EXIT_CODE="${trivyExit}" \
                            python:3.12-alpine \
                            python3 scripts/ci/trivy-report.py || true
                    """

                    if (fileExists('trivy-summary.txt')) {
                        def trivySummary = readFile('trivy-summary.txt').trim()
                        currentBuild.description = currentBuild.description
                            ? "${currentBuild.description} | ${trivySummary}"
                            : trivySummary
                    }

                    if (trivyExit == 2) {
                        currentBuild.result = 'UNSTABLE'
                        echo '⚠️ Trivy encontrou vulnerabilidades/problemas High ou Critical. Build marcado como UNSTABLE.'
                    } else if (trivyExit != 0) {
                        error("Falha ao executar o Trivy (exit code ${trivyExit}).")
                    }
                }
            }
        }

        stage('Dependency-Track Upload') {
            when {
                not { branch 'main' }
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                withCredentials([string(credentialsId: 'dependencytrack-token', variable: 'DEPENDENCY_TRACK_API_KEY')]) {
                    script {
                        sh '''
                            docker run --rm \
                                --volumes-from "$(hostname)" \
                                -v parkpulse-m2:/root/.m2:ro \
                                -v trivy-cache:/root/.cache \
                                -w "${WORKSPACE}" \
                                aquasec/trivy:latest \
                                fs --offline-scan --format cyclonedx --output sbom.cdx.json .
                        '''

                        def dtrackExit = sh(
                            returnStatus: true,
                            script: '''
                                docker run --rm \
                                    --add-host=host.docker.internal:host-gateway \
                                    --volumes-from "$(hostname)" \
                                    -w "${WORKSPACE}" \
                                    -e DEPENDENCY_TRACK_URL="${DEPENDENCY_TRACK_URL:-http://host.docker.internal:8081}" \
                                    -e DEPENDENCY_TRACK_API_KEY="${DEPENDENCY_TRACK_API_KEY}" \
                                    -e DEPENDENCY_TRACK_PROJECT_NAME="ParkPulse" \
                                    -e DEPENDENCY_TRACK_PROJECT_VERSION="${BRANCH_NAME:-${GIT_BRANCH:-main}}" \
                                    python:3.12-alpine \
                                    python3 scripts/ci/dependencytrack-upload.py
                            '''
                        )

                        if (fileExists('dependencytrack-summary.txt')) {
                            def dtrackSummary = readFile('dependencytrack-summary.txt').trim()
                            currentBuild.description = currentBuild.description
                                ? "${currentBuild.description} | ${dtrackSummary}"
                                : dtrackSummary
                        }

                        if (dtrackExit != 0) {
                            error("Falha ao enviar SBOM para o Dependency-Track (exit code ${dtrackExit}).")
                        }
                    }
                }
            }
        }

        stage('DefectDojo Upload') {
            when {
                not { branch 'main' }
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                withCredentials([
                    string(credentialsId: 'defectdojo-token', variable: 'DEFECTDOJO_API_KEY'),
                    usernamePassword(credentialsId: 'GustavoGGF', usernameVariable: 'GITHUB_USER', passwordVariable: 'GITHUB_TOKEN')
                ]) {
                    script {
                        def dojoExit = sh(
                            returnStatus: true,
                            script: '''
                                docker run --rm \
                                    --add-host=host.docker.internal:host-gateway \
                                    --volumes-from "$(hostname)" \
                                    -w "${WORKSPACE}" \
                                    -e DEFECTDOJO_URL="${DEFECTDOJO_URL:-http://host.docker.internal:8080}" \
                                    -e DEFECTDOJO_API_KEY="${DEFECTDOJO_API_KEY}" \
                                    -e DEFECTDOJO_PRODUCT_NAME="ParkPulse" \
                                    -e DEFECTDOJO_ENGAGEMENT_NAME="Jenkins CI" \
                                    -e BUILD_NUMBER="${BUILD_NUMBER}" \
                                    -e GIT_BRANCH="${BRANCH_NAME:-${GIT_BRANCH:-}}" \
                                    -e GIT_COMMIT="${GIT_COMMIT:-}" \
                                    -e GITHUB_TOKEN="${GITHUB_TOKEN}" \
                                    -e GITHUB_REPO="GustavoGGF/ParkPulse" \
                                    python:3.12-alpine \
                                    python3 scripts/ci/defectdojo-upload.py
                            '''
                        )

                        if (fileExists('defectdojo-summary.txt')) {
                            def dojoSummary = readFile('defectdojo-summary.txt').trim()
                            currentBuild.description = currentBuild.description
                                ? "${currentBuild.description} | ${dojoSummary}"
                                : dojoSummary
                        }

                        if (dojoExit != 0) {
                            error("Falha ao enviar relatórios para o DefectDojo (exit code ${dojoExit}).")
                        }
                    }
                }
            }
        }

        stage('Build Docker Image') {
            when {
                branch 'main'
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                sh '''
                    set -eu
                    docker build -t parkpulse:latest -t "parkpulse:${BUILD_NUMBER}" .
                    docker build -t parkpulse-nginx:latest -t "parkpulse-nginx:${BUILD_NUMBER}" -f infra/nginx/Dockerfile infra/nginx
                '''
            }
        }

        stage('Deploy & Cleanup (Docker Swarm)') {
            when {
                branch 'main'
                expression { env.SKIP_PIPELINE != 'true' }
            }
            steps {
                sh '''
                    set -eu

                    for svc in parkpulse_nginx parkpulse_app-blue parkpulse_app-green; do
                        if ! docker service inspect "${svc}" >/dev/null 2>&1; then
                            echo "ERROR: Service '${svc}' not found in Docker Swarm. Update the 'parkpulse' stack in Portainer with the new docker-compose.yml first."
                            exit 1
                        fi
                    done

                    docker service update --image parkpulse-nginx:latest parkpulse_nginx || true

                    BLUE_REPLICAS=$(docker service inspect --format '{{.Spec.Mode.Replicated.Replicas}}' parkpulse_app-blue)
                    if [ "${BLUE_REPLICAS}" -ge 1 ]; then
                        OLD_COLOR="blue"
                        TARGET_COLOR="green"
                    else
                        OLD_COLOR="green"
                        TARGET_COLOR="blue"
                    fi

                    TARGET_SVC="parkpulse_app-${TARGET_COLOR}"
                    OLD_SVC="parkpulse_app-${OLD_COLOR}"
                    echo "Blue/Green deploy: active=${OLD_COLOR} -> target=${TARGET_COLOR}"

                    docker service update --force --image parkpulse:latest --replicas 1 "${TARGET_SVC}"

                    echo "Waiting up to 120s for ${TARGET_SVC} to become healthy..."
                    HEALTHY=0
                    for i in $(seq 1 24); do
                        CID=$(docker ps -q --filter "label=com.docker.swarm.service.name=${TARGET_SVC}" --filter "status=running" | head -n 1 || true)
                        if [ -n "${CID}" ]; then
                            STATUS=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "${CID}" 2>/dev/null || echo "unknown")
                            echo "[${i}/24] ${TARGET_SVC} (${CID}) health=${STATUS}"
                            if [ "${STATUS}" = "healthy" ]; then
                                HEALTHY=1
                                break
                            fi
                        else
                            echo "[${i}/24] ${TARGET_SVC} container not running yet..."
                        fi
                        sleep 5
                    done

                    if [ "${HEALTHY}" -ne 1 ]; then
                        echo "ERROR: ${TARGET_SVC} failed to become healthy within 120s. Rolling back target to 0 replicas without touching Nginx."
                        docker service scale "${TARGET_SVC}=0" || true
                        exit 1
                    fi

                    NGINX_CID=$(docker ps -q --filter "label=com.docker.swarm.service.name=parkpulse_nginx" --filter "status=running" | head -n 1 || true)
                    if [ -z "${NGINX_CID}" ]; then
                        echo "ERROR: Running container for parkpulse_nginx not found."
                        exit 1
                    fi

                    echo "Switching Nginx upstream to http://app-${TARGET_COLOR}:8080..."
                    docker exec "${NGINX_CID}" sh -c 'printf "set \\$parkpulse_upstream http://app-%s:8080;\n" "$1" > /etc/nginx/conf.d/upstream.inc && nginx -t && nginx -s reload' _ "${TARGET_COLOR}"

                    echo "Smoke-testing Nginx /actuator/health..."
                    docker exec "${NGINX_CID}" sh -c "wget -qO- http://127.0.0.1/actuator/health | grep -q '\"status\":\"UP\"'"

                    echo "Scaling down old service ${OLD_SVC} to 0..."
                    docker service scale "${OLD_SVC}=0"

                    docker system prune -f || true
                '''
            }
        }
    }

    post {
        always {
            script {
                if (env.SKIP_PIPELINE != 'true' && env.BRANCH_NAME != 'main') {
                    sh 'rm -f "${WORKSPACE}/sonarqube-report.md" "${WORKSPACE}/snyk-report.md" "${WORKSPACE}/defectdojo-report.md" "${WORKSPACE}/dependencytrack-report.md"; docker run --rm --volumes-from "$(hostname)" -w "${WORKSPACE}" python:3.12-alpine python3 scripts/ci/ci-summary.py || true'
                    archiveArtifacts artifacts: 'ci-summary-report.md', allowEmptyArchive: true
                }
            }
        }
        success {
            echo '✅ Pipeline CI do ParkPulse concluído com sucesso!'
        }
        failure {
            echo '❌ Falha no pipeline CI do ParkPulse. Verifique os logs acima.'
        }
    }
}