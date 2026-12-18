<p align="center">CAE Implementation</p>

---

<br>

### Clean Use Cases for Java

This Java 25 Maven project implements the [Clean Use Cases concept](../../concept/README.md). The concept guide describes use-case contracts, dependency ports, and the execution lifecycle.

#### Add the Maven dependency

```xml
<dependency>
    <groupId>com.clean-arch-enablers</groupId>
    <artifactId>clean-use-cases</artifactId>
    <version>1.0.0-RC1</version>
</dependency>
```

Maven brings in Clean Ontology, Clean Execution Context, Clean Trier, Clean Mapped Exceptions, Clean Autofeatures, and Clean Setup automatically with this artifact.

<br>

#### Execute a function use case

Extend `FunctionUseCase<I, O>`, declare `@UseCase`, and implement `runInternalFlow(input, context)`. Call `execute(input, context)` with a non-null input and a fresh execution context carrying the actor. Both edge and internal use cases start an inbound flow.

The flow verifies input and checks authorization before consulting the cache. On a miss, Trier runs the business operation with the declared retry policies. A successful, non-null result populates the cache. Post-execution hooks see the completed outcome once per invocation, including cache hits and rejected requests.

Register each use case and port adapter as a singleton at application startup. Reuse those instances for the lifetime of the process. Keep request-specific state in local variables or the execution context so concurrent calls remain independent.

Cached functions share their local cache across invocations. Choose a key that distinguishes all inputs and ownership boundaries that affect the result.

<br>

#### Call a dependency through a port

Declare a dependency contract with `@Port` and extend one of the types in `com.cae.clean_use_cases.ports.specifics`. The adapter implements `runStep`. The use case calls `execute` with its current execution context.

| Port | Invocation | Result |
| --- | --- | --- |
| `FunctionPort<I, O>` | `execute(input, context)` | `O` |
| `ConsumerPort<I>` | `execute(input, context)` | `void` |
| `SupplierPort<O>` | `execute(context)` | `O` |
| `RunnablePort` | `execute(context)` | `void` |

```java
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_ontology.Port;
import com.cae.clean_use_cases.ports.specifics.FunctionPort;

@Port(necessityType = Port.NecessityType.PERSISTENCE_LAYER)
abstract class FindName extends FunctionPort<String, String> {}

class InMemoryFindName extends FindName {
    private final java.util.Map<String, String> names = java.util.Map.of("42", "Ada");

    @Override
    protected String runStep(String id, ExecutionContext context) {
        return this.names.get(id);
    }
}
```

Each call adds one outbound step to the current inner flow under the declared port name. The step records its own timing, input, output and failure. The caller can recover from a failed step and still complete the flow successfully. Workflow hooks run at the use-case boundary.

`@Autoretry` repeats only the adapter operation within that step. `FunctionPort` also supports `@Autocache` using the step input as the key source. Each call records a fresh step even when the shared adapter returns a cached result.

<br>

#### Project layout

| Path | Purpose |
| --- | --- |
| `src/main/java/com/cae/clean_use_cases/` | Java source package for the implementation. |
| `src/test/java/com/cae/clean_use_cases/` | JUnit tests for the Java implementation. |
| `pom.xml` | Maven coordinates and Java build configuration. |

<br>
<br>

---

<p align="center">clean software, made easy.</p>
