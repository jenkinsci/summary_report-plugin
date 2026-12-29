# Summary Display Plugin

[![Jenkins Plugin](https://img.shields.io/jenkins/plugin/v/summary_report.svg)](https://plugins.jenkins.io/summary_report/)
[![Jenkins Plugin Installs](https://img.shields.io/jenkins/plugin/i/summary_report.svg?color=blue)](https://plugins.jenkins.io/summary_report/)
[![Build Status](https://ci.jenkins.io/buildStatus/icon?job=Plugins%2Fsummary_report-plugin%2Fmaster)](https://ci.jenkins.io/job/Plugins/job/summary_report-plugin/job/master/)
[![GitHub license](https://img.shields.io/github/license/jenkinsci/summary_report-plugin.svg)](LICENSE)

<a href="https://jenkins.io">
    <img width="400" src="https://www.jenkins.io/images/jenkins-logo-title-dark.svg" alt="Jenkins logo"> 
</a>

Show a custom summary of your build on the build page and the project page.
Your build writes one or more small XML files. The plugin turns them into fields, tables, tabs and accordions.

![Summary report on the project page](docs/images/project-page.png)

## Table of contents

- [Features](#features)
- [Getting started](#getting-started)
  - [Freestyle jobs](#freestyle-jobs)
  - [Pipeline jobs](#pipeline-jobs)
- [Report format](#report-format)
  - [Section](#section)
  - [Field](#field)
  - [Table](#table)
  - [Tabs](#tabs)
  - [Accordion](#accordion)
  - [Card](#card)
  - [Allowed attribute values](#allowed-attribute-values)
  - [Complete example](#complete-example)
- [JSON reports](#json-reports)
- [YAML reports](#yaml-reports)
- [REST API](#rest-api)
- [Security](#security)
- [Contributing](#contributing)
- [Maintainers](#maintainers)
- [License](#license)

## Features

- Rich summary on the **build page**, and optionally on the **project page** (latest completed build). Each report
  section is shown as a row of the page's summary, next to the artifacts and test results, with its own icon.
- Building blocks: **fields** (label and value, optional link and status icon), **tables** (colors, alignment, tooltips, links, status icons, optional sorting), **tabs**, **collapsible accordions**, and **Bootstrap 5 cards**.
- Any number of report files per build, one section per file. Works in Freestyle and Pipeline jobs, including
  several stages publishing to the same summary.
- Remembers the selected tab and open accordions (per report file) in the browser.
- Works with Jenkins' Content Security Policy (no inline JavaScript).

## Getting started

### Freestyle jobs

1. Make your build write a report file, for example `report.xml`. See [Report format](#report-format) and the
   [complete example](docs/examples/summary-report.xml).
2. In a **Freestyle** job, add the post-build action **Archive the artifacts** and include the report files.
   The plugin reads reports from the archived artifacts, so this step is required.
3. Add the post-build action **Publish Summary Reports**:
   - **Files to parse**: an Ant-style pattern, relative to the archived artifacts (for example `report.xml` or
     `reports/*.xml`). Separate several patterns with commas.
   - **Show on Project Page**: clear it to show the summary on the build page only.
     This is useful for long reports.

   ![Publisher configuration](docs/images/configure.png)

4. Run the build. The summary appears on the build page:

   ![Summary report on the build page](docs/images/build-page.png)

   If **Show on Project Page** is checked, the project page shows the summary of the latest completed build
   below the job's other summaries, with a link to that build (see the screenshot at the top).

### Pipeline jobs

Archive the report files, then publish them with the `summaryReport` step:

```groovy
pipeline {
  agent any
  stages {
    stage('Build') {
      steps {
        sh './build.sh'                      // writes reports/build.xml
        archiveArtifacts 'reports/build.xml'
      }
    }
    stage('Test') {
      steps {
        sh './test.sh'                       // writes reports/test.xml
        archiveArtifacts 'reports/test.xml'
      }
    }
  }
  post {
    always {
      summaryReport 'reports/*.xml'
    }
  }
}
```

| Parameter            | Description                                                                                 |
|----------------------|---------------------------------------------------------------------------------------------|
| `name`               | Comma-separated Ant patterns, relative to the archived artifacts. Required.                  |
| `shownOnProjectPage` | Show the summary on the job page as well. Default `true`. |
| `allowEmpty` | Set to `false` to fail the build when no archived report matches. Default `true`. |
| `failOnError` | Result when a report cannot be parsed. Choose `none` (default), `unstable`, or `failure`. |

For example: `summaryReport name: 'reports/*.xml', shownOnProjectPage: false`.

**Several stages:** `summaryReport` can be called in several stages, including parallel ones. A build always has
**one** summary: each call adds the files that have not been published yet, and a file is never shown twice, even
if patterns overlap. Files are identified by their path in the archived artifacts: if a later stage archives a
file with the **same path** again, the summary shows the new content instead of the old, and publishing the file again
only logs `Skipping '<file>': a report with this name was already published in this build`, without checking the new
content for `failOnError`. Give each stage's reports distinct names. Sections appear in the order they were published,
and in file-name order within one call.
To move a section, give it an [`order`](#section). Lower orders come first, across all calls, and sections with
the same order keep the order above.
Publishing once in `post { always { … } }` is the simplest way to get a summary even when a stage fails.

The job page shows the summary when the **last successful** build has one (the standard Jenkins behaviour for
Pipeline jobs). Freestyle job pages show the latest completed build with a summary, looking back at most 25
completed builds.

### Errors

If a file cannot be parsed, the summary shows **Parsing File Error** with the reason and a link to the file.
The summary is read from the archived reports. If these are deleted later, for example because the job only keeps the
artifacts of its latest builds, the summary shows **Missing Report** with the name of each file. Builds from plugin
versions that stored the reports in `build.xml` keep their summary.
If no file in the archive matches the pattern, the build log says so.
By default, neither condition changes the build result.
The archive directory must exist. As before, a missing archive causes the step to fail even with `allowEmpty: true`.

To require at least one report and mark
the build unstable if any matching report cannot be parsed, use:

```groovy
summaryReport name: 'reports/*.xml', allowEmpty: false, failOnError: 'unstable'
```

For Freestyle jobs, uncheck **Allow empty results** and select **unstable** under
**Build result on report parsing errors** for the same behaviour.

Each call checks its own set of patterns. A match for any pattern satisfies `allowEmpty: false`.
Only new parsing errors affect `failOnError`. Valid reports still appear in the summary.
These settings can worsen the overall build result without interrupting subsequent Pipeline steps.

## Report format

Each XML file contains exactly **one `<section>`**. A section holds any mix of fields, tables, tabs, accordions and cards,
which are displayed in document order.

```xml
<section name="Build Summary">
  <field name="Build status" value="All targets succeeded"/>
  <table>...</table>
  <tabs>...</tabs>
  <accordion name="...">...</accordion>
  <card title="Build details">
    <field name="Build number" value="42"/>
  </card>
</section>
```

### Section

| Attribute   | Description                                                                                                                                          |
|-------------|------------------------------------------------------------------------------------------------------------------------------------------------------|
| `name`      | Title of the section, shown at the top of its row.                                                                                                   |
| `fontcolor` | Title color, see [colors](#allowed-attribute-values).                                                                                                |
| `order`     | Where the section is shown, lower first: a whole number from -2147483648 to 2147483647. Sections without one, or with any other value, count as `0`. |

### Field

A label with a value. The value can be a link. Text inside the element (usually in a `CDATA` block) is shown below
the field as preformatted text.

| Attribute          | Description                                                                                       |
|--------------------|---------------------------------------------------------------------------------------------------|
| `name`             | Label.                                                                                            |
| `value`            | Value.                                                                                            |
| `href`             | Makes the value a link. Relative links are resolved against the build, e.g. `artifact/report.html` or `console`. |
| `titlecolor`       | Color of the whole field.                                                                         |
| `detailcolor`      | Color of the value.                                                                               |
| `status`           | `success`, `unstable`, `failure`, `aborted` or `notbuilt`. Shows the Jenkins status icon, in the color of the status, before the value. The value keeps its own color. |
| `delta`            | `yes` or `true` shows the change against the previous build next to the value, see below.         |
| `higher-is-better` | `no` or `false` when a lower value is better, for example for warnings. The default is `true`.    |

```xml
<field name="Test report" value="Open the archived report" href="artifact/report.xml"/>
<field name="Release notes" value="jenkins.io" href="https://www.jenkins.io/"/>
<field name="Notes" value="Compiler output">
  <![CDATA[Compiled 128 classes in 14.2 s
Packaged summary_report.hpi (212 KB)]]>
</field>
```

> [!NOTE]
> `CDATA` content is shown as plain text. HTML inside it is displayed as text and is not rendered.
> Use the `href` attribute to make links.

With `delta`, the field is compared with the field of the same name in the previous completed build, in the
section of the same name from the same report file and in the tab or accordion of the same name. When there are
several such fields, the first is compared with the first, the second with the second, and so on. If both values
are plain decimal numbers, or both are percentages such as `96.09%`, the change is shown after the value, for
example `(+12)` or `(-0.69%)`. It is green when the value got better, red when it got worse, and in the normal
color when it did not change, for example `(0)` or `(0.00)`. Nothing is shown when the previous completed build
has no such field, or when its report file is no longer in the archived artifacts. Nothing is shown either when a
value is not a plain decimal number (`1,686`, `1e3` and `182 ms` are not) or has more than 50 digits before or
after the decimal point.

```xml
<field name="Unit tests" value="1686" delta="true"/>
<field name="Warnings" value="3" delta="true" higher-is-better="false"/>
```

### Table

Rows are `<tr>` elements and cells are `<td>` elements. Every row should have the same number of cells.

| `<table>` attribute | Description                                                                                  |
|---------------------|----------------------------------------------------------------------------------------------|
| `header`            | `yes` or `true` renders the first row as column headers without enabling sorting.                      |
| `sorttable`         | `yes` makes the columns sortable. The first row becomes the header; click a header to sort.  |

| `<td>` attribute | Description                                                          |
|------------------|----------------------------------------------------------------------|
| `value`          | Cell text.                                                           |
| `title`          | Tooltip shown when hovering the cell.                                |
| `href`           | Makes the cell text a link (relative links are resolved against the build). |
| `bgcolor`        | Background color.                                                    |
| `fontcolor`      | Text color.                                                          |
| `fontattribute`  | Font weight: `normal`, `bold`, `bolder`, `lighter` or `100`–`900`.   |
| `align`          | `left`, `center`, `right` or `justify`.                              |
| `width`          | Cell width, e.g. `200`, `150px`, `25%`, `10em`.                      |
| `status`         | `success`, `unstable`, `failure`, `aborted` or `notbuilt`. Shows the Jenkins status icon, in the color of the status, before the value. The value keeps its own color. |

Like a field, a cell can also contain text (for example in a `CDATA` block). It is shown as preformatted text.

```xml
<table sorttable="yes">
  <tr>
    <td value="Module" fontattribute="bold"/>
    <td value="Tests" fontattribute="bold" align="center"/>
    <td value="Status" fontattribute="bold" align="center"/>
  </tr>
  <tr>
    <td value="core"/>
    <td value="412" align="center"/>
    <td value="PASSED" bgcolor="#dcfce7" fontcolor="#166534" fontattribute="bold" align="center" title="All tests passed"/>
  </tr>
  <tr>
    <td value="ui"/>
    <td value="58" align="center"/>
    <td value="UNSTABLE" bgcolor="#fef9c3" fontcolor="#854d0e" fontattribute="bold" align="center" title="2 tests failed"/>
  </tr>
</table>
```

![Sortable table](docs/images/sortable-table.png)

### Tabs

A `<tabs>` element contains one or more `<tab name="...">` elements. A tab can contain **fields and tables**,
but not other tabs or accordions.

```xml
<tabs>
  <tab name="Performance">
    <field name="Average response time" value="182 ms" detailcolor="green"/>
    <table>...</table>
  </tab>
  <tab name="Static analysis">
    <field name="Warnings" value="3 new, 12 fixed"/>
  </tab>
</tabs>
```

![Tabs](docs/images/tabs.png)

### Accordion

A collapsible block. It is closed by default and can contain **fields and tables**, but not tabs or other accordions.

| Attribute | Description                                                                                         |
|-----------|-----------------------------------------------------------------------------------------------------|
| `name`    | Title of the accordion.                                                                             |
| `open`    | `yes` or `true` shows the accordion open when the page loads. A reader who closes it finds it closed the next time. |

```xml
<accordion name="Environment details">
  <field name="Agent" value="linux-amd64-07"/>
  <field name="JDK" value="Temurin 21.0.5"/>
</accordion>
<accordion name="Failed tests" open="yes">
  <field name="LoginTest" value="timed out after 30 s"/>
</accordion>
```
### Card

A Bootstrap 5 card container. It can contain **fields, tables, and tabs**.

| Attribute | Description |
|-----------|-------------|
| `title` | Title displayed at the top of the card. |

Example:

```xml
<card title="Build summary">
  <field name="Build result" value="SUCCESS"/>
  <field name="Build number" value="42"/>
</card>
```
### Allowed attribute values

Reports are produced by builds, so the plugin only accepts safe values. A value that does not match is
**ignored**, and the element is displayed without it.

| Kind                                                      | Accepted values                                                              |
|-----------------------------------------------------------|------------------------------------------------------------------------------|
| Colors (`fontcolor`, `bgcolor`, `titlecolor`, `detailcolor`) | Jenkins theme colors (`success`, `warning`, `danger`, `info`, `muted`, `text`, `background`), a color name (`red`), a hex value (`#f00`, `#ff0000`, `#ff000080`), `rgb()`/`rgba()`/`hsl()`/`hsla()` with numbers |
| `width`                                                   | a number, optionally followed by `px`, `%`, `em`, `rem`, `ex`, `ch`, `vw`, `vh` or `pt` |
| `fontattribute`                                           | `normal`, `bold`, `bolder`, `lighter`, `100` … `900`                           |
| `align`                                                   | `left`, `center`, `right`, `justify`                                         |
| `status`                                                  | `success`, `unstable`, `failure`, `aborted`, `notbuilt` or `not_built`, in any case, so a Pipeline can pass `currentBuild.currentResult` as it is |
| `href`                                                    | `http://`, `https://` and `mailto:` URLs, or relative links                  |

### Complete example

[`docs/examples/summary-report.xml`](docs/examples/summary-report.xml) uses every element and produces the
screenshots on this page.

## JSON reports

A report can also be a JSON file. A file whose name ends in `.json`, in any case (`.JSON` too), is read as JSON
and gives the same summary as the XML report with the same content.

```json
{
  "$schema": "https://raw.githubusercontent.com/jenkinsci/summary_report-plugin/master/docs/schema/summary-report.schema.json",
  "section": {
    "name": "Build Summary",
    "content": [
      { "type": "field", "name": "Build status", "value": "All targets succeeded", "detailcolor": "green" },
      {
        "type": "table",
        "sorttable": "yes",
        "rows": [
          [ { "value": "Module", "fontattribute": "bold" }, { "value": "Tests", "fontattribute": "bold" } ],
          [ { "value": "core" }, { "value": 412, "align": "center" } ]
        ]
      },
      { "type": "tabs", "tabs": [ { "name": "Performance", "content": [ { "type": "field", "name": "Average", "value": "182 ms" } ] } ] },
      { "type": "accordion", "name": "Environment details", "content": [ { "type": "field", "name": "JDK", "value": "Temurin 21.0.5" } ] },
            {
        "type": "card",
        "title": "Build details",
        "content": [
          { "type": "field", "name": "Build number", "value": "42" }
        ]
      }
    ]
  }
}
```

- The file is an object with one `section`. Its `content` is a list, shown in order. Each entry has a `type`:
  `field`, `table`, `tabs`, `accordion` or `card`.
- The keys are the XML attributes of the same name. The text of a field or of a cell is given as `text`.
  A table needs `rows` (a list of rows, each a list of cells) and tabs need `tabs`.
- A value is a string, a number or a boolean. `null` is not accepted.
- The format is described by a JSON Schema (draft-07):
  [`docs/schema/summary-report.schema.json`](docs/schema/summary-report.schema.json). The optional `$schema` key
  at the top lets an editor check and complete the file. The plugin does not read it.
- [`docs/examples/summary-report.json`](docs/examples/summary-report.json) is the complete example in JSON.

JSON reports are checked more strictly than XML reports:

- An unknown key is an **error**, and so is a key that is used twice. The file is not shown; the summary shows
  **Parsing File Error** with the reason, and the line and column where there is one (not for a file that is
  over one of the limits below, empty or unreadable).
- A file can be at most **1 MiB**, and objects and lists can be nested at most **16** levels deep
  (a valid report needs fewer). A file can have at most **250,000** JSON tokens (every key, value, `{`, `}`,
  `[` and `]` is one token), and a number can have at most **100** digits.
- A file can match the schema and still be refused by these limits: the schema cannot express them.

## YAML reports

A report can also be a YAML file. A file whose name ends in `.yml` or `.yaml`, in any case (`.YML` too), is read
as YAML. The format is the one of [JSON reports](#json-reports), written in YAML: the same keys, the same checks
and the same limits.

```yaml
section:
  name: Build Summary
  content:
    - type: field
      name: Build status
      value: All targets succeeded
      detailcolor: green
    - type: table
      sorttable: yes
      rows:
        - - { value: Module, fontattribute: bold }
          - { value: Tests, fontattribute: bold }
        - - { value: core }
          - { value: 412, align: center }
    - type: tabs
      tabs:
        - name: Performance
          content:
            - { type: field, name: Average, value: 182 ms }
    - type: accordion
      name: Environment details
      content:
        - { type: field, name: JDK, value: Temurin 21.0.5 }
    - type: card
      title: Build details
      content:
        - { type: field, name: Build number, value: "42" }
```

- A value is kept as it is written. A number or a boolean is not converted: `1.50` stays `1.50` and `yes`
  stays `yes`.
- An unknown key, a key that is used twice or a value of the wrong type is an **error**, as in JSON. The summary
  shows **Parsing File Error** with the reason.
- [`docs/examples/summary-report.yaml`](docs/examples/summary-report.yaml) is the complete example in YAML. It is
  valid against the [JSON Schema](docs/schema/summary-report.schema.json), and so is the example above.

Some rules are for YAML only:

- The file holds **one document**. A second one after `---` is an error, even an empty one.
- A value that is left empty is refused, and so are `null` and `~`. An empty string is written `""`.
  Put a color such as `"#1d4ed8"` in quotes: without them, YAML reads the `#` as the start of a comment and the
  value is empty.
- Aliases (`*name`) are refused, and so are anchors (`&name`) on a mapping, a list or a key, and merge keys
  (`<<`).
- Tags on a value (`!name`, `!!str`) are refused.

The limits are the ones of JSON reports: a file can be at most **1 MiB**, mappings and lists can be nested at
most **16** levels deep, a file can have at most **250,000** tokens and a number that is not in quotes can have
at most **100** digits.

## REST API

The summary is part of the build's [remote access API](https://www.jenkins.io/doc/book/using/remote-access-api/),
so scripts and dashboards can read its values. It is included from `depth=1`:

```bash
curl -u user:api-token "https://jenkins.example.com/job/my-job/42/api/json?depth=1"
```

`api/xml?depth=1` gives the same data as XML. To get only part of the summary, use `tree`. This example
returns each section's name and the name and value of its top-level fields (`-g` stops curl from reading the
brackets):

```bash
curl -g -u user:api-token "https://jenkins.example.com/job/my-job/42/api/json?tree=actions[report[sections[name,content[name,value]]]]"
```

The summary is the action whose `_class` is `hudson.plugins.summary_report.SummaryReportBuildAction`:

```json
{
  "_class": "hudson.plugins.summary_report.SummaryReportBuildAction",
  "report": {
    "sections": [
      {
        "content": [
          {
            "_class": "hudson.plugins.summary_report.report.Field",
            "href": null,
            "name": "Build status",
            "text": null,
            "type": "field",
            "value": "All targets succeeded"
          },
          {
            "_class": "hudson.plugins.summary_report.report.Table",
            "header": true,
            "rows": [
              { "cells": [ { "href": null, "text": null, "title": null, "value": "Module" } ] },
              { "cells": [ { "href": null, "text": null, "title": null, "value": "core" } ] }
            ],
            "type": "table"
          }
        ],
        "name": "Build Summary"
      }
    ]
  }
}
```

- The `type` of each `content` entry says what it is: `field`, `table`, `tabs` or `accordion`, as in JSON reports.
- The keys follow [JSON reports](#json-reports). A field has `name`, `value`, `href` and `text`. A table has
  `header` and `rows`; each row has `cells`, and each cell has `value`, `title`, `href` and `text`. Tabs have
  `tabs`, each with a `name` and `content`. An accordion has a `name` and `content`.
- `header` is `true` when the first row of a table is a header row, which is also the case for sortable tables.
- Colors, font weight, alignment, width, sorting, `open`, `status`, `delta`, `higher-is-better` and the change
  against the previous build are not included.
- `href` is the link from the report after the same safety check as the build page: an unsafe link is `null`,
  and a relative link is relative to the build.
- A report file that could not be read is left out. Its error is shown on the build page only.
- A job's `api/json` includes the summaries of its builds only from `depth=2`. For a job with many builds that
  is a lot of data, so use `tree` to ask for what you need.

## Security

Report files come from builds and are treated as untrusted input:

- Text is always HTML-escaped, so a report cannot inject markup or scripts.
- Links accept only `http://`, `https://`, `mailto:` and relative URLs. Other schemes such as `javascript:`, `data:` or `ftp:` are dropped.
- Style attributes accept only the [allowed values](#allowed-attribute-values).
- Files with a `DOCTYPE` declaration are rejected. This protects against XXE and entity expansion attacks.
- An XML report can be at most **1 MiB**, and its elements can be nested at most **16** levels deep. These are the limits of JSON and YAML reports.
- The plugin uses no inline JavaScript and bundles no third-party JavaScript libraries.

Please report security issues privately as described in the
[Jenkins security policy](https://www.jenkins.io/security/reporting/), not in public issues.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). To try your changes in a local Jenkins:

```bash
mvn hpi:run
```

Then open <http://localhost:8080/jenkins/>. Release notes are published on
[GitHub Releases](https://github.com/jenkinsci/summary_report-plugin/releases).

## Maintainers

- [@mPokornyETM](https://github.com/mPokornyETM)
- [@vidhumahajan](https://github.com/vidhumahajan)
- [@ambarox](https://github.com/ambarox)
- [@ayyYoSam](https://github.com/ayyYoSam)

This plugin is actively maintained. Co-contributors and feedback are welcome — please open an
[issue](https://github.com/jenkinsci/summary_report-plugin/issues) or pull request.

## License

All source code is licensed under the [MIT license](LICENSE).

---

[Jenkins community](https://www.jenkins.io/participate/) • [Report a bug](https://github.com/jenkinsci/summary_report-plugin/issues)
