# Building MAT with Maven

This page describes how Memory Analyzer can be built using Maven/Tycho. The build will
* build all MAT bundles
* execute all tests
* (optional) run [SpotBugs](https://spotbugs.github.io/) static checks
* build eclipse features containing the MAT plugins and produce an update site (p2 repository) with them
* produce standalone (Eclipse RCP based) products for different OS platforms
* produce a software bill of materials listing
* sign and upload the produced artifacts (when executed on the Eclipse Jenkins server)

## Prerequisites

### Clone the Source Code from Git
MAT sources are in a Git repository, therefore you need a git client. Have a look at [Contributor_Reference.md#Get the source](Contributor_Reference.md#Get the source)

### Use Java 21 for the Build
MAT bundles require Java 21. The build uses the `mat-2026-03` target, based on Eclipse 4.39, and Tycho 4.0.9. The CI build uses Temurin JDK 21, which is the recommended JDK for local builds and tests.
Make sure the JAVA_HOME environment variable is set to point to a JDK 21 installation.

Newer JDKs can build MAT, but 15 tests that read IBM dump files fail on JDK 24 and later. IBM DTFJ expects the JDK-internal ASM classes that those JDKs removed. Use JDK 21 when you need the complete test suite.

### Install and Configure Maven
The Memory Analyzer build requires Maven 3.9.x. The build enforces Maven 3.9 or newer, and CI uses Maven 3.9.16. Maven 3.10 is not supported by the current Tycho version and fails during project scanning. It is already present on the Jenkins server at Eclipse. For a local build, download it from [here](http://maven.apache.org/download.html).

If you need to set a proxy for Maven, a snippet like this can be added to the Maven settings file:

```
  <proxies>
    <proxy>
      <active>true</active>
      <protocol>http</protocol>
      <port>8080</port>
      <host>myproxy_host</host>
      <nonProxyHosts>non_proxy_hosts</nonProxyHosts>
    </proxy>
  </proxies>
```

More information on Maven settings: http://maven.apache.org/ref/3.9.5/maven-settings/settings.html

## Building MAT from Sources

### Execute the build
* Open a console and go into the ''<mat_src>/parent'' folder (it contains the parent pom.xml)
* To build MAT with the default profile (build-snapshot) simply execute
```mvn clean install```
* This will cause a fresh build of all bundles, execute tests, build eclipse features, an update site (p2 repository) and standalone products
* To run SpotBugs checks in addition to the build, execute
```mvn clean install spotbugs:spotbugs```
* To skip the SWTBot UI tests, as CI does, use the `skip-ui-tests` profile:
```mvn clean install -Pskip-ui-tests```
* The license check can fail on unvetted target-platform content. To report these failures without failing a local build, use:
```mvn clean install -Ddash.fail=false```

### Where to find the results?
You can find the results of the build in the corresponding .../target/ directories for each plugin, feature, etc... Of particular interest are:
* ''<mat_src>/org.eclipse.mat.updatesite/target/site/'' - it contains a p2 repository with MAT features
* ''<mat_src>/org.eclipse.mat.product/target/products/'' - it contains all standalone RCP applications

## Building MAT Standalone RCPs from an Existing MAT Update Site

### Configure and execute the build
* Open a console and go into the ''<mat_src>/parent'' folder (it contains the parent pom.xml)
* To produce only the standalone products, using an already existing MAT repository (i.e. without building the bundles again) specify that the ''build-release-rcp'' profile is used when you start maven:
```mvn clean install -P build-release-rcp```
* It will take the already existing MAT plugins/features from the repository specified by the ''mat-release-repo-url'' property in ''<mat_src>/parent/pom.xml''. One can overwrite this location when calling maven. For example, to build products with the older 1.5.0 release, use:
```mvn clean install -P build-release-rcp -Dmat-release-repo-url=http://download.eclipse.org/mat/1.5/update-site```

### Where to find the results?
You can find the standalone products under ''<mat_src>/org.eclipse.mat.product/target/products/''

## Further Information
* The platforms for which RCPs are built are specified in the ''<mat_src>/parent/pom.xml'' file

## Known Problems
### Wrong file permissions
When building MAT on a Windows box, the RCPs for any other OS will not have the proper permissions (e.g. the executables won't have the x flag). Building under Linux or other non-Windows OS helps.

### UI tests
The `org.eclipse.mat.ui.rcp.tests` tests open SWTBot windows. Use `-Pskip-ui-tests` for a non-UI build, as in CI.

### IBM dump tests on newer JDKs
On JDK 24 and later, 15 tests that read IBM dump files fail because IBM DTFJ refers to the removed JDK-internal ASM classes. Use JDK 21 for the full test suite.

### Tests that inspect local JVMs
`AcquireDumpTest` and `ExtractCollectionEntriesTest3` heap-dump every local JVM whose command line contains `org.eclipse.mat.tests`. Running Maven with `-pl ...org.eclipse.mat.tests` or `-rf :org.eclipse.mat.tests` causes the Maven JVM itself to match and can produce about 629 spurious failures. To run only these tests, change to `plugins/org.eclipse.mat.tests` and run `mvn verify` there.

### License check
The Dash license check can fail on unvetted target-platform content, such as `com.github.spotbugs.plugin.eclipse 4.10.5` from the SpotBugs update site. Use `-Ddash.fail=false` for a local build when you need to report the issue without failing the build.

## Jenkins Job at Eclipse
The Jenkins continuous integration instance of the Memory Analyzer Project at the Eclipse is https://ci.eclipse.org/mat/.

### Snapshot / Nightly builds
The [''tycho-mat-nightly''](https://ci.eclipse.org/mat/job/tycho-mat-nightly/) job is triggered when changes are pushed to the `master` branch and produces a snapshot build (see Building MAT from Sources) above.

One can find the bill of matterials under [Last build artifacts: bill of materials](https://ci.eclipse.org/mat/job/tycho-mat-nightly/lastSuccessfulBuild/artifact/)

The job is additionally configured to sign the plugins and features in the update site, and to upload all artifacts to the download server.
One can download such nightly/snapshot builds here: http://www.eclipse.org/mat/snapshotBuilds.php

Info: 
* Signing is activated by the build-server profile (i.e. with parameter `-P build-server` added to the maven command)
* The macOS builds are also notarized by the [mac-sign job](https://ci.eclipse.org/mat/job/mac-sign/) (committers only), which is automatically triggered after a successful snapshot build.

### Release Builds
The job [''mat-standalone-packages''](https://ci.eclipse.org/mat/job/mat-standalone-packages/) can only be triggered manually to build the MAT standalone packages/products using an already existing MAT update site. This can be used in the following scenario - MAT has contributed its bundles and features to the simultaneous Eclipse release as part of a milestone or a release candidate. After the simultaneous release is complete, we would like to have exactly these bundles also packed in the standalone packages, potentially including also the final version of the dependencies (part of the same simultaneous release).

The job is configured to use the ''build-release-rcp'' profile when calling maven.

The job may need to be changed for each new release.

After building the packages the macOS build needs to be notarized using the [''mac-sign job''](https://ci.eclipse.org/mat/job/mac-sign/) (committers only), with the parameter of the actual relative location of the dmg file on the download server.

The downloads can then be tested.

The job [''mat-promote-release''](https://ci.eclipse.org/mat/job/mat-promote-release/) (committers only) copies the files to their final location so they can be downloaded by all the users.

The job [''update_latest_update-site''](https://ci.eclipse.org/mat/job/update_latest_update-site/) (committers only) copies a particular release update site to the /mat/latest/update-site

