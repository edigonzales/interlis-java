FROM eclipse-temurin:25.0.5_8-jdk-noble@sha256:3c35c595580ae3342eb34e5832e8e516ded8e767efa4a5fe61b8644d44847b8e
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl git python3 time perl xz-utils \
 && rm -rf /var/lib/apt/lists/*
WORKDIR /opt/node
RUN curl --fail --show-error --silent --location --remote-name https://nodejs.org/dist/v24.22.0/SHASUMS256.txt \
 && curl --fail --show-error --silent --location --remote-name https://nodejs.org/dist/v24.22.0/node-v24.22.0-linux-arm64.tar.xz \
 && awk '$2 == "node-v24.22.0-linux-arm64.tar.xz"' SHASUMS256.txt | sha256sum -c - \
 && tar -xJf node-v24.22.0-linux-arm64.tar.xz --strip-components=1 \
 && rm node-v24.22.0-linux-arm64.tar.xz \
 && ./bin/node --version
ENV PATH=/opt/node/bin:$PATH
