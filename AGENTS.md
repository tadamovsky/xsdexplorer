# CLAUDE.md

Guidance for working in this repository.

## What this is

Xsd Explorer — a desktop JavaFX application that visualizes XML Schema (XSD)
structure in an XMLSpy-like diagram view. Users open `.xsd` / `.zip` files or a
directory, browse the schema as an interactive node tree, validate `.xml` files
against the loaded schema, generate sample XML, and flatten multi-file schemas
into one. See https://xsdexplorer.com.

- Java 17 (plain JDK, no bundled JavaFX needed), Maven, JavaFX from Maven (`javafx.version` in pom.xml; modular — see `src/main/java/module-info.java`).
- Main class: `com.xsdexplorer.XsdExplorer` (extends `javafx.application.Application`).
- XSD parsing uses **Apache Xerces 2.12.2 with the XML Schema 1.1 edition**
  (`xercesimpl-xsd11`), not the vanilla Xerces on Maven Central. The app inspects
  the Xerces PSVI / `XSModel` API directly to build the diagram.

## Build & run

```bash
mvn clean package                 # build (produces target/xsdexplorer.jar)
mvn javafx:run                    # run during development (openjfx plugin)
mvn test                          # run TestNG tests
```

Packaged distribution (Windows exe + zip bundles) is built under the
`buildPackage` profile:

```bash
mvn clean package -PbuildPackage  # launch4j exe + assembly zips (nojdk, windows)
```



```bash
java -cp "./modules/lib/*" -p ./modules -m xsdexplorer/com.xsdexplorer.XsdExplorer
```

## Layout

- `src/main/java/com/xsdexplorer/` — application root package.
  - `XsdExplorer.java` — JavaFX app: menu bar, drag-and-drop file loading, XML
    validation (`MyXML11Configuration` sets the XSD 1.1 schema version so
    assertions run), background version check.
  - `XsdTreeView.java`, `TreeNodeControl.java`, `XsdTreeNode.java`, `NodeLabel.java`,
    `AttributeNode.java`, `ConnEdges.java`, `SubstEdges.java`, `RecursionNode.java`,
    `DummyRootNode.java` — the diagram: custom `Pane`-based layout and rendering of
    the schema node tree, connector edges, and substitution/recursion handling.
  - `GlobalsToolbar.java` — right-side panel listing global elements/types and node
    properties.
  - `LogView.java` — bottom log/message pane (`Kind` = SUCCESS/ERROR/…).
  - `ComplexTypeExtractor.java`, `AnnotationExtractor.java`, `SchemaUtil.java` —
    helpers over the Xerces `XSModel`.
  - `RecentItems.java`, `VersionChecker.java`, `ExternalEditor.java` — misc app services.
- `loader/` — schema loading. `SchemaLoader` drives Xerces `XMLSchemaLoader`,
  merges grammars, and produces an `XSModel`; `SchemaLoaderTask` runs it off the UI
  thread (`javafx.concurrent.Task`). `EntityResolverImpl` + `resources/xml-catalog.xml`
  resolve imports. `FromZip` / `FromDirectory` handle non-single-file sources.
  `RootSelector` picks the root element; `XsdInfoLoader` detects XSD 1.0 vs 1.1.
- `serialize/` — serialize an `XSModel` (subtree) back to XSD text
  (`SchemaSerializer` and per-construct serializers).
- `tools/gensample/` — generate a sample XML instance from the schema (uses `xeger`
  for regex-pattern sample values). FXML: `resources/.../GenSampleOptions.fxml`.
- `tools/flatten/` — flatten a multi-file schema into a single XSD (`FlattenDialog`).
- `uihelpers/` — reusable JavaFX bits: `ZoomableScrollPane`, `DragResizer`,
  `FilterableTreeItem`, `Utils` (Preferences access, clipboard).
- `settings/` — About / Settings / version-update dialogs.
- `src/main/resources/` — `styles.css`, icons/images, FXML, XML catalog.
- `src/test/java/` — TestNG tests (serialization, gensample, root selection, type extraction).
- `createLibs/` — vendored Xerces XML-Schema-1.1 source, kept for reference only.
  **Not application source — do not treat files under `createLibs/` as part of the app.**
- `assembly/` — assembly descriptors for the packaged bundles.

## Conventions & gotchas

- The diagram is hand-drawn layout (custom `Pane` subclasses computing positions),
  not standard JavaFX controls — changes to node sizing/spacing ripple through
  `XsdTreeView` metrics and the edge classes.
- XSD 1.1 assertions only fire when the schema version is explicitly set on the
  Xerces validator — see `MyXML11Configuration` in `XsdExplorer.java` and
  `SchemaLoader.XML_SCHEMA_VERSION`.
- All schema loading happens on a background `Task`; UI updates go through
  `Platform.runLater` / task callbacks. Don't touch JavaFX nodes off the FX thread.
- New packages that use FXML or reflection must be `opens`/`exports`-ed in
  `module-info.java`, and new dependencies added there as `requires`.
- User preferences (recent files, settings) use `java.util.prefs` via `Utils.getPreferences()`.

## Release / new version

When a new feature is submitted and a version update is requested:

1. Increment the project version in `pom.xml` (`<version>`). Keep the three-number
   format: `1.0.3` → `1.0.4`. This is the only version to bump — the About dialog
   and `VersionChecker` read it from Maven's generated
   `META-INF/maven/com.xsdtools/xsdexplorer/pom.properties`.
2. Commit the version bump (and the feature) locally.
3. Create an annotated tag matching the new version, with a `v` prefix:

   ```bash
   git tag -a v1.0.4 -m "Release v1.0.4"
   ```

   `VersionChecker` compares GitHub `tag_name` values like `v1.0.4` against the
   `pom.xml` version. The `.github/workflows/build.yml` job creates a GitHub
   Release (notes + `xsdexplorer*.zip` assets) when the push is a tag
   (`github.ref_type == 'tag'`).
4. Push both `main` and the tag:

   ```bash
   git push origin main
   git push origin v1.0.4
   ```
