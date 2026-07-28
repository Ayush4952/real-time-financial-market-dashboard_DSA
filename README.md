# Real-time Financial Market Dashboard

A Java Swing desktop application that simulates live AAPL, GOOG and MSFT
quotes while calculating financial indicators on background threads.

## Features

- Responsive Swing interface with a live quote table
- Adjustable simulated market-data speed
- Bounded producer–consumer queue
- Thread-safe historical data snapshots
- Concurrent simple moving-average calculations
- Configurable indicator worker count
- Custom Java2D price and moving-average chart
- Progress, validation, overflow reporting and graceful shutdown

## Requirements

- JDK 17 or newer
- Visual Studio Code with the Extension Pack for Java

## Run in Visual Studio Code

1. Open this repository as a folder.
2. Open `src/main/java/com/coventry/marketdashboard/Main.java`.
3. Select **Run** above the `main` method, or use the
   **Run Financial Market Dashboard** launch configuration.

## Build from a terminal

```bash
mkdir -p build/classes
javac --release 17 -d build/classes $(find src/main/java -name "*.java")
java -cp build/classes com.coventry.marketdashboard.Main
```
