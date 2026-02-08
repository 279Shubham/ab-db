# SQL Profiler Agent - Build Guide

## Prerequisites

Ensure you have the following installed:
- **Java**: JDK 17 or higher
- **Gradle**: 8.5 or higher (or use Gradle wrapper)
- **Git**: For version control

## Building the SQL Profiler Agent

### Option 1: Using Gradle Wrapper (Recommended)

First, create the Gradle wrapper in the project root:

```bash
cd /Users/shubhamsharma/Documents/learning-repos/AB-DB
gradle wrapper --gradle-version 8.5
```

Then build the sql-profiler-agent module:

```bash
# Build only the agent module
./gradlew :sql-profiler-agent:build

# Build and skip tests
./gradlew :sql-profiler-agent:build -x test

# Build with verbose output
./gradlew :sql-profiler-agent:build --info
```

### Option 2: Using System Gradle

If you have Gradle installed system-wide:

```bash
cd /Users/shubhamsharma/Documents/learning-repos/AB-DB

# Build the agent
gradle :sql-profiler-agent:build

# Build without tests
gradle :sql-profiler-agent:build -x test

# Run specific Gradle task
gradle :sql-profiler-agent:classes
```

### Option 3: Build All Modules

```bash
# Build entire project (plugin + agent)
./gradlew build

# Build without tests
./gradlew build -x test

# Clean and rebuild
./gradlew clean build
```

## Build Output

After successful build, the output will be located at:

```
sql-profiler-agent/build/libs/
├── sql-profiler-agent-0.1.0.jar          # Regular JAR
└── sql-profiler-agent-0.1.0-all.jar      # Fat JAR (with all dependencies)
```

## Running the Built Agent

### As Standalone CLI

```bash
java -jar sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar --help
```

### As Java Agent

```bash
java -javaagent:sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar \
     -jar your-application.jar
```

## Common Gradle Tasks

```bash
# List all available tasks
./gradlew tasks

# List tasks for specific module
./gradlew :sql-profiler-agent:tasks

# Build with dependency tree
./gradlew :sql-profiler-agent:dependencies

# Run only unit tests
./gradlew :sql-profiler-agent:test

# Check code quality (if configured)
./gradlew :sql-profiler-agent:check

# Run application (if main class is configured)
./gradlew :sql-profiler-agent:run

# Build without daemon
./gradlew --no-daemon :sql-profiler-agent:build

# Build with specific Java version
./gradlew -Dorg.gradle.java.home=/path/to/java17 :sql-profiler-agent:build
```

## Gradle Wrapper Commands

After creating the wrapper:

```bash
# Make wrapper executable (may be needed on first run)
chmod +x gradlew

# View Gradle wrapper version
./gradlew --version

# Update wrapper to new Gradle version
./gradlew wrapper --gradle-version 8.6
```

## Troubleshooting

### Issue: Gradle command not found

**Solution**: Install Gradle or use the wrapper:
```bash
brew install gradle  # macOS
# OR
gradle wrapper --gradle-version 8.5
chmod +x gradlew
```

### Issue: Java version incompatibility

**Solution**: Ensure JDK 17+ is available:
```bash
# Check current Java version
java -version

# List available Java versions (if using SDKMAN or similar)
sdk list java
```

### Issue: Build fails with dependency errors

**Solution**: Clean and rebuild:
```bash
./gradlew clean build --refresh-dependencies
```

### Issue: P6Spy or MySQL connector not found

**Solution**: The dependencies should be downloaded automatically. If not:
```bash
./gradlew :sql-profiler-agent:downloadDependencies
./gradlew :sql-profiler-agent:build
```

## Development Workflow

### Quick Test Build
```bash
# Fast build without tests
./gradlew :sql-profiler-agent:build -x test
```

### Full Build with Tests
```bash
./gradlew :sql-profiler-agent:build
```

### Rebuild from Scratch
```bash
./gradlew clean :sql-profiler-agent:build
```

### Watch for Changes (if using continuous build)
```bash
./gradlew :sql-profiler-agent:build --continuous
```

## Module Structure

```
sql-profiler-agent/
├── build.gradle.kts          # Module build configuration
├── src/
│   ├── main/
│   │   ├── kotlin/           # Source code
│   │   └── resources/        # Config files
│   └── test/
│       └── kotlin/           # Tests
└── build/                    # Output directory
    ├── classes/
    ├── libs/                 # JAR files
    └── ...
```

## Next Steps

After successful build:

1. **Verify the JAR was created**:
   ```bash
   ls -lh sql-profiler-agent/build/libs/
   ```

2. **Test the standalone agent**:
   ```bash
   java -jar sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar --help
   ```

3. **Use it as a dependency** (in plugin module):
   ```kotlin
   implementation(project(":sql-profiler-agent"))
   ```

For more information, see `README.md` and `.project-context.md`

