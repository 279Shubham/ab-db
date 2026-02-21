# 1. AB-DB: Query Performance A/B Testing Plugin

A powerful plugin and standalone agent for analyzing and comparing SQL query performance directly in your IDE or as a standalone application.

## Features

- 🔍 **@Query Annotation Detection** - Automatically identifies functions marked with `@Query`
- ⚡ **Performance Analysis** - Captures execution plans and metrics
- 🔄 **A/B Testing** - Compare different query versions side-by-side
- 📊 **Real-time Metrics** - Query execution time, row counts, and execution plans
- 🐳 **Docker Support** - Works with local MySQL database in Docker
- 🎯 **Standalone Agent** - Use as standalone CLI tool or Java agent without the plugin
- 🔌 **Multi-Module** - Modular architecture (plugin + agent)

## Project Structure

AB-DB is a **multi-module Gradle project**:

```
AB-DB/
├── plugin/              # IntelliJ IDEA Plugin Module
└── sql-profiler-agent/  # Standalone Agent Module
```

### Module 1: SQL Profiler Agent (`sql-profiler-agent/`)
Standalone module that can be used independently:
- **Executable JAR** with CLI interface
- **Java Agent** for bytecode instrumentation
- **Library** for embedding in other applications
- **No IntelliJ dependency required**

### Module 2: Plugin (`plugin/`)
IntelliJ IDEA plugin that uses the SQL Profiler Agent:
- Gutter icons for `@Query` annotations
- Query execution dialog
- A/B testing UI in IntelliJ
- Depends on: `sql-profiler-agent` module

## Prerequisites

- **Java**: JDK 17 or higher
- **Kotlin**: 2.0.0 or higher
- **MySQL**: Running locally in Docker
- **IDE** (optional):
  - IntelliJ IDEA 2024.1+ (for plugin development)
  - VS Code with Kotlin extension (for standalone agent)

## Quick Start

### 1. Clone and Setup

```bash
git clone https://github.com/yourusername/AB-DB.git
cd AB-DB
```

### 2. Build Everything

```bash
# Build all modules
./gradlew build

# Build only the agent
./gradlew :sql-profiler-agent:build

# Build only the plugin
./gradlew :plugin:build
```

### 3. Use the Standalone Agent

```bash
# Run standalone agent (CLI)
java -jar sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar --help

# Use as Java agent with your application
java -javaagent:sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar \
     -jar your-application.jar
```

### 4. Develop with IntelliJ Plugin

```bash
./gradlew :plugin:runIde
```

## Database Setup

Start MySQL in Docker:

```bash
docker run --name ab-db-mysql \
  -e MYSQL_ROOT_PASSWORD=root \
  -e MYSQL_DATABASE=testdb \
  -p 3306:3306 \
  -d mysql:8.0
```

Configure in the plugin/agent:
- Host: `localhost`
- Port: `3306`
- Database: `testdb`
- Username: `root`
- Password: `root`

## Building Individual Modules

### SQL Profiler Agent (Standalone)

```bash
# Build standalone JAR with dependencies
./gradlew :sql-profiler-agent:build

# Output: sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar

# Run with CLI
java -jar sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar

# Run as Java agent
java -javaagent:sql-profiler-agent/build/libs/sql-profiler-agent-0.1.0-all.jar=config=config.yaml \
     -jar your-app.jar
```

### IntelliJ Plugin

```bash
# Build plugin distribution
./gradlew :plugin:build

# Run plugin in IDE
./gradlew :plugin:runIde

# Run tests
./gradlew :plugin:test
```

## Development

### IDE Setup

**IntelliJ IDEA:**
1. Open the project in IntelliJ IDEA
2. Gradle syncs automatically
3. Use built-in run configurations

**VS Code:**
1. Install Kotlin Language extension (fwcd.kotlin)
2. Install Gradle extension (vscjava.vscode-gradle)
3. Use Gradle tasks in command palette

### Building

```bash
# Clean and build
./gradlew clean build

# Build with tests
./gradlew build

# Skip tests
./gradlew build -x test

# Run specific module tests
./gradlew :sql-profiler-agent:test
```

### Common Tasks

```bash
# Build all modules
./gradlew build

# Run agent CLI
./gradlew :sql-profiler-agent:run

# Run plugin in IntelliJ
./gradlew :plugin:runIde

# Build plugin distribution
./gradlew :plugin:buildPlugin

# Clean all
./gradlew clean
```

## Module Details

### SQL Profiler Agent

**Entry Points:**
- **CLI**: `com.abdb.agent.Main` - Command-line interface for standalone use
- **Java Agent**: `com.abdb.agent.Agent` - Java agent entry points (premain/agentmain)

**Features:**
- Direct database query execution
- Query plan capture (EXPLAIN)
- Performance metrics collection
- 5x execution for reliable statistics
- Configurable via CLI or config file

**Usage Examples:**

```bash
# Show help
java -jar sql-profiler-agent.jar --help

# Run with configuration file
java -jar sql-profiler-agent.jar \
  --config /path/to/config.yaml \
  --output results.json

# Use as Java agent
java -javaagent:sql-profiler-agent.jar=config=config.yaml \
     -Dcom.abdb.agent.output=results.json \
     -jar myapp.jar
```

### Plugin Module

**IntelliJ Plugin Features:**
- Gutter icons on `@Query` annotated methods
- Query input dialog
- A/B testing side-by-side comparison window
- Real-time performance metrics display
- Integration with sql-profiler-agent module

## Contributing

1. Fork the repository
2. Create a feature branch: `git checkout -b feature/your-feature`
3. Make changes in appropriate module
4. Test locally:
   - `./gradlew build` - Build all modules
   - `./gradlew test` - Run all tests
   - `./gradlew :plugin:runIde` - Test plugin in IDE
5. Commit and push: `git push origin feature/your-feature`
6. Create a Pull Request

## License

MIT License - see LICENSE file for details

## Support

For issues or questions:
- Open an issue on GitHub
- Check the `.project-context.md` for detailed project information
- Review module-specific documentation in each module's directory

