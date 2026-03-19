# GraphMa Operator Family

This document provides a visual representation of the GraphMa operator hierarchy and organization.

## Operator Family Diagram

```mermaid
%%{init: {'theme': 'base', 'themeVariables': { 'primaryColor': '#e8f4f8', 'primaryTextColor': '#2c3e50', 'primaryBorderColor': '#3498db', 'lineColor': '#2c3e50', 'secondaryColor': '#f0f7ff', 'tertiaryColor': '#fff'}}}%%
flowchart TB
    subgraph GraphMa["🔷 GraphMa Pipeline Operators"]
        direction TB
        
        subgraph Sources["📂 Data Sources (graphma-data)"]
            direction LR
            subgraph Formats["File Formats"]
                Mtx["Mtx\n(Matrix Market)"]
                Dot["Dot\n(GraphViz)"]
                Gml["Gml\n(Graph Modeling)"]
                GraphML["GraphML\n(XML-based)"]
            end
            subgraph Databases["Graph Databases"]
                SSDB["SSDB\n(SuiteSparse)"]
                FormatsDB["FormatsDB\n(Multi-format)"]
            end
            subgraph Inception["RDF Processing"]
                Rdf["Rdf\n(N-Triples Parser)"]
                RdfConverter["RdfToBinaryConverter"]
            end
        end

        subgraph Core["⚙️ Graph Operators (graphma-core)"]
            direction TB
            
            subgraph Centralities["📊 Centralities"]
                direction LR
                PageRank["PageRank"]
                Betweenness["Betweenness\nCentrality"]
                Closeness["Closeness\nCentrality"]
                Degree["Degree\nCentrality"]
                Eigenvector["Eigenvector\nCentrality"]
                Katz["Katz\nCentrality"]
                ClusterCoef["Clustering\nCoefficient"]
            end
            
            subgraph Clustering["🔗 Clustering"]
                direction LR
                ConnComp["Connected\nComponent"]
                KCores["K-Cores"]
                LabelProp["Label\nPropagation"]
            end
            
            subgraph Metrics["📏 Graph Metrics"]
                direction LR
                Diameter["Diameter"]
                Radius["Radius"]
                GraphCenter["Graph\nCenter"]
                GraphPeriphery["Graph\nPeriphery"]
            end
            
            subgraph Transform["🔄 Transform"]
                direction LR
                MtxToGraph["MtxToUndirected\nGraph"]
                GraphToSimple["GraphToSimple\nGraph"]
            end
            
            subgraph Partitioning["✂️ Partitioning"]
                direction LR
                BipartitePart["Bipartite\nPartitioning"]
            end

            subgraph Sinks["📤 Sinks"]
                direction LR
                Debug["Debug"]
            end
        end

        subgraph Benchmarks["⏱️ Benchmarks (graphma-benchmarks)"]
            direction LR
            GraphIngestion["GraphIngestion\nOperator"]
            StreamingBench["Streaming\nBenchmarks"]
        end
    end

    Sources --> Transform
    Transform --> Centralities
    Transform --> Clustering
    Transform --> Metrics
    Transform --> Partitioning
    Centralities --> Sinks
    Clustering --> Sinks
    Metrics --> Sinks
    Partitioning --> Sinks
    
    style GraphMa fill:#f0f7ff,stroke:#3498db,stroke-width:2px
    style Sources fill:#e8f8e8,stroke:#27ae60,stroke-width:2px
    style Core fill:#fff3e0,stroke:#e67e22,stroke-width:2px
    style Benchmarks fill:#fce4ec,stroke:#e91e63,stroke-width:2px
    style Formats fill:#e3f2fd,stroke:#2196f3
    style Databases fill:#e3f2fd,stroke:#2196f3
    style Inception fill:#e3f2fd,stroke:#2196f3
    style Centralities fill:#fff8e1,stroke:#ffc107
    style Clustering fill:#fff8e1,stroke:#ffc107
    style Metrics fill:#fff8e1,stroke:#ffc107
    style Transform fill:#fff8e1,stroke:#ffc107
    style Partitioning fill:#fff8e1,stroke:#ffc107
    style Sinks fill:#fff8e1,stroke:#ffc107
```

## Operator Categories

### 📂 Data Sources (`graphma-data`)

| Category | Operator | Description |
|----------|----------|-------------|
| **File Formats** | `Mtx` | Matrix Market format parser |
| | `Dot` | GraphViz DOT format parser |
| | `Gml` | Graph Modeling Language parser |
| | `GraphML` | XML-based graph format parser |
| **Databases** | `SSDB` | SuiteSparse Matrix Collection access |
| | `FormatsDB` | Multi-format graph database |
| **RDF Processing** | `Rdf` | N-Triples RDF format traverser |
| | `RdfToBinaryConverter` | RDF to binary conversion CLI tool |

### ⚙️ Graph Operators (`graphma-core`)

| Category | Operator | Description |
|----------|----------|-------------|
| **Centralities** | `PageRank` | PageRank algorithm for node importance |
| | `BetweennessCentrality` | Shortest-path betweenness |
| | `ClosenessCentrality` | Average distance to all nodes |
| | `DegreeCentrality` | Node degree-based importance |
| | `EigenvectorCentrality` | Influence-based centrality |
| | `KatzCentrality` | Relative influence with attenuation |
| | `ClusteringCoefficient` | Local clustering coefficient |
| **Clustering** | `ConnectedComponent` | Find connected components |
| | `KCores` | K-core decomposition |
| | `LabelPropagation` | Community detection |
| **Metrics** | `Diameter` | Longest shortest path |
| | `Radius` | Minimum eccentricity |
| | `GraphCenter` | Central nodes by eccentricity |
| | `GraphPeriphery` | Peripheral nodes |
| **Transform** | `MtxToUndirectedGraph` | MTX → JGraphT graph |
| | `GraphToSimpleGraph` | Remove self-loops/multi-edges |
| **Partitioning** | `BipartitePartitioning` | Bipartite graph partitioning |
| **Sinks** | `Debug` | Pipeline debugging output |

### ⏱️ Benchmarks (`graphma-benchmarks`)

| Operator | Description |
|----------|-------------|
| `GraphIngestionOperator` | Stateful operator for graph ingestion benchmarks |
| `GraphMaIngestionBenchmark` | JMH benchmark for KPI-1.2 validation |
| `GraphMaStreamingIngestionBenchmark` | Streaming latency benchmarks |

## Pipeline Data Flow

```
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐
│   Data Source   │ ──▶ │    Transform    │ ──▶ │    Compute      │ ──▶ │      Sink       │
│                 │     │                 │     │                 │     │                 │
│  • Mtx/Dot/Gml  │     │  • MtxToGraph   │     │  • Centralities │     │  • Debug        │
│  • SSDB         │     │  • ToSimple     │     │  • Clustering   │     │  • ForNext      │
│  • RDF          │     │                 │     │  • Metrics      │     │  • Collect      │
└─────────────────┘     └─────────────────┘     └─────────────────┘     └─────────────────┘
```

## Integration with Magma

GraphMa operators are built on top of the **Magma** streaming pipeline framework:

- All operators implement `Pipeline.Stage<T, P>` 
- Operators are composed using `Composer<P, Pipeline.Stage<T, P>>`
- Data flows through `Pipe<T>` abstractions
- Operators leverage `Traversable<T>` for lazy evaluation

This allows seamless composition:

```java
ForNext.build(System.out::println)
    .compose(PageRank.centrality())
    .compose(MtxToUndirectedGraph.of(DefaultEdge.class))
    .apply(DataSource.of(SSDB.SMALL))
    .evaluate();
```

