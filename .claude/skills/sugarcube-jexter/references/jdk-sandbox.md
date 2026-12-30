# A full JDK in the sandbox

The project needs **JDK 25**: `--release 25`, and class files that nothing older reads. The sandbox often holds a JRE, or an older JDK.
The Temurin archive comes from GitHub, needs no root, and is what `scripts/setup.sh` fetches:

```bash
mkdir -p /opt/jdk25
curl -fsSL "https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25%2B36/OpenJDK25U-jdk_x64_linux_hotspot_25_36.tar.gz" | tar xz -C /opt/jdk25 --strip-components 1
export JAVA_HOME=/opt/jdk25 PATH="/opt/jdk25/bin:$PATH"
javac -version
```

- Each shell call is fresh: export again, or call `javac` by its absolute path.
- « class file has wrong version 69.0 » or « UnsupportedClassVersionError … 69.0 »: a JDK older than 25 is on the path.
- The archive has no `jmods/`: the packaged applications (`jpackage`) are built on a desktop.
- `pip install jdk4py` gives a trimmed runtime, without `javac`.
