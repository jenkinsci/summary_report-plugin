/*
 * The MIT License
 *
 * Copyright (c) 2012, Thomas Deruyter, Raynald Briand
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package hudson.plugins.summary_report;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.model.AbstractProject;
import hudson.model.Action;
import hudson.model.Job;
import hudson.model.Run;
import hudson.plugins.summary_report.report.Report;
import hudson.plugins.summary_report.report.Sanitizer;
import hudson.plugins.summary_report.report.Section;
import java.io.File;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import jenkins.model.RunAction2;
import jenkins.tasks.SimpleBuildStep;
import org.kohsuke.stapler.export.Exported;
import org.kohsuke.stapler.export.ExportedBean;

/**
 * Class describing action performed on build page.
 */
@ExportedBean
public class ACIPluginBuildAction implements Action, Serializable, SimpleBuildStep.LastBuildAction, RunAction2 {

    /**
     * Id of the class.
     */
    private static final long serialVersionUID = 1L;

    // Restored by RunAction2.onAttached and RunAction2.onLoad.
    private transient Run<?, ?> build;

    // Kept for XStream when loading older build.xml files.
    private String result;

    @SuppressFBWarnings(
            value = "SE_BAD_FIELD",
            justification = "Persisted by Jenkins XStream in build.xml, not Java serialization")
    private Report report;

    private ArrayList<FileError> fileErrors = new ArrayList<>();

    // Keep the original field type so Jenkins can deserialize older build.xml entries.
    @Deprecated
    private ArrayList<ArrayList<String>> fileError;

    /**
     * Report files (relative to the artifacts directory) already parsed into this action.
     * {@code null} for actions stored by older plugin versions.
     */
    private ArrayList<String> publishedFiles;

    /**
     * Whether the summary is shown on the project page. {@code null} for actions stored by older
     * plugin versions, in which case the job's publisher configuration decides.
     */
    private Boolean shownOnProjectPage;

    @Override
    public void onAttached(Run<?, ?> run) {
        this.build = run;
    }

    @Override
    public void onLoad(Run<?, ?> run) {
        this.build = run;
    }

    /**
     * Constructor.
     *
     * @param build
     *            The current build
     * @param files
     *            The report files, relative to the artifacts directory
     */
    public ACIPluginBuildAction(final Run<?, ?> build, final ArrayList<String> files) {
        this.build = build;
        this.report = new Report();
        this.publishedFiles = new ArrayList<String>();
        addFiles(files);
    }

    /**
     * Parse report files and append them to this summary. A file whose name ends with {@code .json}, in any
     * case, is read by {@link ParserJson}, one whose name ends with {@code .yml} or {@code .yaml}, in any case,
     * by {@link ParserYaml}; every other file is read by {@link ParserXml}. Files that were already published
     * for this build are skipped, so several publish calls (e.g. one per Pipeline stage) never show a report
     * twice.
     *
     * @param files the report files, relative to the artifacts directory
     * @return the files that were skipped because a file with the same name was already published
     */
    public final synchronized List<String> addFiles(final List<String> files) {
        if (publishedFiles == null) {
            publishedFiles = new ArrayList<String>();
        }
        List<String> sorted = new ArrayList<String>(files);
        Collections.sort(sorted);
        List<String> skipped = new ArrayList<String>();
        for (String currentReport : sorted) {
            String key = currentReport.replace(File.separatorChar, '/');
            if (publishedFiles.contains(key)) {
                skipped.add(key);
                continue;
            }
            publishedFiles.add(key);

            String path = build.getArtifactsDir().getAbsolutePath() + File.separatorChar + currentReport;
            // a file that ends with .json is read as JSON and one that ends with .yml or .yaml as YAML;
            // any other file is read as XML, as before
            final String resParse;
            final Section section;
            final String name = key.toLowerCase(Locale.ROOT);
            if (name.endsWith(".json")) {
                ParserJson parseur = new ParserJson(path);
                resParse = parseur.parse();
                section = parseur.result();
            } else if (name.endsWith(".yml") || name.endsWith(".yaml")) {
                ParserYaml parseur = new ParserYaml(path);
                resParse = parseur.parse();
                section = parseur.result();
            } else {
                ParserXml parseur = new ParserXml(path);
                resParse = parseur.parse();
                section = parseur.result();
            }
            if (resParse.equals("")) {
                section.setFileName(key);
                this.report.addSection(section);
            } else {
                fileErrors.add(new FileError(key, "Cause : " + resParse));
            }
        }
        return skipped;
    }

    /**
     * Pipeline jobs get the project action through Jenkins core's last-successful-build mechanism.
     * Freestyle jobs get it from {@link ACIPluginPublisher#getProjectAction}, so nothing is
     * returned for them here to avoid showing the summary twice.
     */
    @Override
    public Collection<? extends Action> getProjectActions() {
        Job<?, ?> job = build.getParent();
        if (job instanceof AbstractProject) {
            return Collections.emptyList();
        }
        return Collections.singleton(new ACIPluginProjectAction(job));
    }

    /**
     * Full name of the job, used to keep remembered UI state apart between jobs.
     */
    public String getJobFullName() {
        return build.getParent().getFullName();
    }

    /**
     * Whether the summary should be shown on the project page.
     *
     * @return the stored setting, or {@code null} if this action was stored by an older version
     */
    public Boolean getShownOnProjectPage() {
        return shownOnProjectPage;
    }

    /**
     * Set whether the summary should be shown on the project page.
     *
     * @param shownOnProjectPage the setting; the last publish call of a build wins
     */
    public void setShownOnProjectPage(final boolean shownOnProjectPage) {
        this.shownOnProjectPage = shownOnProjectPage;
    }

    /**
     * Get Report. In the REST API, the report is shown from {@code depth=1} of the build.
     */
    @Exported(inline = true)
    public Report getReport() {
        return report;
    }

    /** A report that failed to parse, with a path relative to the archived artifacts. */
    public static final class FileError implements Serializable {
        private static final long serialVersionUID = 1L;
        private static final String ARTIFACT_PREFIX = "artifact/";

        private final String fileName;
        private final String message;

        private FileError(String fileName, String message) {
            this.fileName = fileName;
            this.message = message;
        }

        private static FileError fromLegacy(String href, String message) {
            // Older controllers used the platform's file separator in artifact links.
            String path = href == null ? "" : href.replace('\\', '/');
            String fileName = path.startsWith(ARTIFACT_PREFIX) ? path.substring(ARTIFACT_PREFIX.length()) : null;
            return new FileError(fileName, message);
        }

        public String getFileName() {
            return fileName;
        }

        public String getMessage() {
            return message;
        }

        public String resolveHref(String base) {
            return fileName == null ? null : Sanitizer.resolve(ARTIFACT_PREFIX + fileName, base);
        }
    }

    private Object readResolve() {
        if (fileErrors == null) {
            fileErrors = new ArrayList<>();
        }
        if (fileError != null) {
            // The old build-page link and message were the last two entries in each row.
            for (List<String> row : fileError) {
                if (row == null || row.size() < 6) {
                    continue;
                }
                fileErrors.add(FileError.fromLegacy(row.get(4), row.get(5)));
            }
            fileError = null;
        }
        return this;
    }

    /**
     * Returns the reports that failed to parse.
     */
    public ArrayList<FileError> getFileError() {
        return fileErrors;
    }

    /**
     * Get current build.
     */
    Run<?, ?> getBuild() {
        return this.build;
    }

    /**
     * Get Build Number.
     */
    public int getBuildNumber() {
        return build.getNumber();
    }

    @Override
    public String getIconFileName() {
        return null;
    }

    @Override
    public String getDisplayName() {
        return null;
    }

    @Override
    public String getUrlName() {
        return null;
    }
}
