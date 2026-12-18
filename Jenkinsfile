pipeline {
    agent any

    options {
        timestamps()
        quietPeriod(30)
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
                    } else if (env.BRANCH_NAME == 'main') {
                        def parentCount = sh(script: 'git rev-list --parents -n 1 HEAD | wc -w', returnStdout: true).trim().toInteger() - 1
                        if (parentCount < 2) {
                            env.SKIP_PIPELINE = 'true'
                            currentBuild.result = 'NOT_BUILT'
                            echo "⏭️ Commit ${scmVars.GIT_COMMIT} na main não é um merge commit (${parentCount} pai). Pulando execução."
                        }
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
                    docker build -t parkpulse:latest -t "parkpulse:${BUILD_NUMBER}" .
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
