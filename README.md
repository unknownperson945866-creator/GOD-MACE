# GOD-MACE

Custom Paper plugin targeting **Minecraft 1.21.11** and **Java 21**.

## Current status

- [x] Maven project structure
- [x] Plugin metadata and `/godmace` command
- [x] Custom tagged GOD MACE item (not an ordinary untagged mace)
- [ ] Reconstruct and document the reference MaceSMP abilities
- [ ] Implement the seven requested GOD MACE abilities
- [ ] Build against Paper 1.21.11
- [ ] Server-side gameplay testing

## Build

Requires JDK 21 and Maven:

```bash
mvn clean package
```

Output: `target/GOD-MACE.jar`

## Command

`/godmace` gives the custom GOD MACE. By default, the command is restricted to operators through the `godmace.admin` permission.

## Reference plugin

The supplied `MaceSMP-1.0.jar` is a compiled JAR, not a source project. Its bytecode must be inspected/reconstructed before claiming that its original ability behavior has been reproduced.

**Important:** The current commit is a project foundation. The seven abilities are not implemented yet.
