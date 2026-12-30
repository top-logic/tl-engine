/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic;

import static java.util.regex.Pattern.*;

import java.io.File;
import java.io.FileFilter;
import java.io.FileReader;
import java.io.IOException;
import java.io.LineNumberReader;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestResult;

import test.com.top_logic.basic.util.AbstractBasicTestAll;

import com.top_logic.basic.col.TupleFactory.Pair;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.ListBinding;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.format.RegExpValueProvider;
import com.top_logic.basic.generate.CopyrightHeader;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.tooling.ModuleLayoutConstants;

/**
 * Tests if the copyright comment, and the class comment is present and correct.
 * <p>
 * If a class should not be checked (for example if the code is generated or foreign), you can
 * configure this test to ignore it in the {@link TypedConfiguration} for tests (for example in
 * "top-logic" its: "top-logic.test.config.xml"). Add an entry with the full qualified name of the
 * class or package that should be ignored.
 * </p>
 * <p>
 * The expected copyright header is configured in {@link Config#getCopyrightHeader()}. With the system
 * property {@value #DO_REPAIR_PROPERTY}, the test writes this header into each file that does not
 * have it, instead of reporting the file.
 * </p>
 * 
 * @author tsa
 */
@DeactivatedTest("Prevent duplicate execution: This is a test that should be run for every project. Such Tests are run via the TestAll, which explizitly calls such tests.")
public class TestComment extends TestCase {

	/**
	 * The {@link TypedConfiguration} of {@link TestComment}.
	 */
	public interface Config extends ConfigurationItem {

		/** Property name of {@link #getIgnore()}. */
		String IGNORE = "ignore";

		/**
		 * The fully qualified names of the classes and packages that should be ignored.
		 */
		@ListBinding(tag = "entry", attribute = "value")
		@Name(IGNORE)
		List<String> getIgnore();

		/** Property name of {@link #getCopyrightHeader()}. */
		String COPYRIGHT_HEADER = CopyrightHeader.CONFIG_ELEMENT;

		/** Property name of {@link #getCopyrightPattern()}. */
		String COPYRIGHT_PATTERN = "copyright-pattern";

		/**
		 * The text of the copyright header each file must have, without the comment characters, with
		 * {@value CopyrightHeader#YEAR} in place of the year.
		 * 
		 * <p>
		 * Both the check and the repair of a file are derived from this text, see
		 * {@link CopyrightHeader}. If not set, a module of the engine has the
		 * {@link CopyrightHeader#defaultHeader(File)}. In any other module, a file needs only some
		 * comment, and the repair reports the missing setting.
		 * </p>
		 */
		@Nullable
		@Name(COPYRIGHT_HEADER)
		String getCopyrightHeader();

		/**
		 * Regular expression to check in the header of a file.
		 * 
		 * <p>
		 * If set, files are checked with this expression instead of {@link #getCopyrightHeader()}. No
		 * header can be derived from an expression: A file that does not match is always reported,
		 * never repaired. Therefore, prefer {@link #getCopyrightHeader()}.
		 * </p>
		 */
		@Format(RegExpValueProvider.class)
		@Name(COPYRIGHT_PATTERN)
		Pattern getCopyrightPattern();

	}

	private static final String ERR_MULTIPLE_COMMENTS = "Multiple comments. ";

	private static final String ERR_LINES_TOO_LONG = "Lines too long. ";

	private static final String ERR_EMPTY_CLASS_COMMENT = "The class comment contains no text. ";

	private static final String ERR_COPYRIGHT_COMMENT = "The copyright comment is wrong. ";

	private static final String ERR_NO_COPYRIGHT = "The copyright comment is missing. ";

	private static final String ERR_NO_REPAIR =
		"To repair it, configure the header of the module as <" + CopyrightHeader.CONFIG_ELEMENT
			+ "> instead of a pattern in its test configuration.";

	private static final String ERR_NO_HEADER_CONFIGURED =
		"No file can be repaired: Configure the header of the module as <" + CopyrightHeader.CONFIG_ELEMENT
			+ "> in its test configuration.";

	private static final String ERR_SVN_PROPERTIES = "Legacy SVN properties found. ";

	/** Name of the system property that requests automatic (partial) repair. */
	public static final String DO_REPAIR_PROPERTY = "TestComment.doRepair";

	private static final Charset SOURCE_ENCODING = StandardCharsets.UTF_8;

	/** Character read in place of bytes that are not valid in the {@link #SOURCE_ENCODING}. */
	private static final String UNDECODABLE = "\uFFFD";

    /**
     * Filter for extracting java src files.
     */
    public static final FileFilter JAVA_DIR_FILTER = new FileFilter() {
        @Override
		public boolean accept(File aFile) {
            String name = aFile.getName();
			return (name.endsWith(".java") && !name.equals("package-info.java")) ||
                (aFile.isDirectory() && !"CVS".equals(name));
        }
    };

	static final Pattern COPYRIGHT_YEAR_PATTERN = Pattern.compile(CopyrightHeader.YEAR_REGEX);

	static final List<Pair<String, Pattern>> CHECKS = Arrays.asList(
		new Pair<>("Legacy file name comment found", compile("\\@\\(\\#\\)")),
		new Pair<>("Legacy @history tag found", compile(
			"^\\s*\\*\\s*\\@history .*\\R(?:\\s*\\*\\s*\\R)*", Pattern.MULTILINE)),
		new Pair<>("Legacy range comment found", compile(
			"^" + "(\\t|    | \\t|  \\t|   \\t)"
				+ "//"
				+ "\\s*"
				+ "(" + "Statics"
				+ "|" + "Constants"
				+ "|" + "Constructor(s)?"
				+ "|" + "(\\w+ )?Attributes"
				+ "|" + "(\\w+ )?Methods( (from|of) [^\\n\\r]*)?"
				+ "|" + "\\w+ implementations"
				+ "|" + "Attribute name constants"
				+ "|" + "Members"
				+ "|" + "Member(s)?"
				+ "|" + "New functions for[^\\r\\n]*"
				+ "|" + "Inner classes"
				+ "|" + "Implemen(t)?ation of [^\\r\\n]+"
				+ ")(\\.)?",
			Pattern.CASE_INSENSITIVE | Pattern.MULTILINE)));

	static final Pattern HEADER_PATTERN = Pattern.compile("\\s*/\\*.*?\\*/\\s*", Pattern.DOTALL);

	static final Pattern PACKAGE_PATTERN = Pattern.compile("^\\s*package\\s", Pattern.MULTILINE);

	private static final String SVN_KEYWORDS = "Revision|Author|Date|Id";

	/**
	 * Check whether the SVN keywords have been expanded, i.e. whether the SVN properties are set.
	 * <p>
	 * The actual keywords have been extracted to prevent the SVN keyword substitution. When there
	 * are no Dollar signs near them, they will not be replaced.
	 * </p>
	 */
	static final Pattern SVN_KEYWORDS_PATTERN =
		Pattern.compile("\\$\\s*\\b(" + SVN_KEYWORDS + ")\\b\\:?[^\\$]*\\$");

    /** Pattern matching lines containing cvs tags. */
	static final Pattern tagPattern =
        Pattern.compile(
           "\\s*\\/?\\*+\\s*\\@(\\w+)");
    
    /** Pattern matching lines containing text. */
	static final Pattern textCommentPattern =
        Pattern.compile(
            "\\s*\\*\\*?\\s*[\\w\\s{@#\\(\\)}]+"); 
                
    /** Check to find the beginning of a class */
	static final Pattern classPattern =
            Pattern.compile(
                "^([^\\*]* )?(class|interface|enum|record|@interface)+");

	static final Pattern javaStartPattern = Pattern.compile("\\s*(?=package )");

	/** Map of directories to ignore */
	Set<String> _ignoreSet;

	/** The expected header, <code>null</code> if none is configured. */
	private CopyrightHeader _copyrightHeader;

	/** @see Config#getCopyrightPattern() */
	private Pattern _copyrightPattern;

	private boolean _repair;

	private List<String> _failures = new ArrayList<>();

	/**
	 * Starts the test for all files in this module.
	 */
	public void testSourceFiles() {
		_failures = new ArrayList<>();
		checkRepairPossible();
		handleDirectory(
			new File(AbstractBasicTestAll.MODULE_LAYOUT.getModuleDir(), ModuleLayoutConstants.SRC_MAIN_DIR), "");
		handleDirectory(AbstractBasicTestAll.MODULE_LAYOUT.getTestSourceDir(), "");
		if (!_failures.isEmpty()) {
			fail(_failures.stream().collect(Collectors.joining("\n")));
		}
	}

    /**
     * Tests the comment of all files in a directory and 
     * calls the test for all sub directories.
     * @param aDir  the directory to start testing. 
     * @param javaName The file name in Java package notation.
     */
	protected void handleDirectory(File aDir, String javaName) {
		if (!aDir.exists()) {
			return;
		}
        handleExistingDirectory(aDir, javaName);
    }

	private void handleExistingDirectory(File aDir, String javaName) {
		int count;
        File[] theJavaFiles = aDir.listFiles(JAVA_DIR_FILTER);
        count = theJavaFiles.length;
        for (int i=0; i<count; i++) {
            File theFile = theJavaFiles[i];
            String baseName = baseName(theFile);
			String javaChildName = javaSubName(javaName, baseName);
            if (theFile.isFile()) {
				doTestFile(javaName, javaChildName, theJavaFiles[i]);
            } else { // theFile.isDirectory()
				handleExistingDirectory(theFile, javaChildName);
            }
        }
	}

	private String javaSubName(String packageName, String simpleName) {
		if ("".equals(packageName)) {
			return simpleName;
		} else {
			return packageName + '.' + simpleName;
		}
	}

    /**
     * File name without file extension.
     */
    private String baseName(File file) {
    	String fileName = file.getName();
		if (file.isDirectory()) {
    		return fileName;
    	} else {
    		int dotIndex = fileName.lastIndexOf('.');
    		if (dotIndex >= 0) {
    			return fileName.substring(0, dotIndex);
    		} else {
    			return fileName;
    		}
    	}
	}
	
	private boolean isIgnored(String packageName, String qualifiedName) {
		return _ignoreSet.contains(qualifiedName) || _ignoreSet.contains(packageName);
	}

	/**
	 * Tests the given file.
	 * 
	 * @param packageName
	 *        The fully qualified package name of the tested file.
	 * @param qualifiedName
	 *        The fully qualified class name.
	 * @param file
	 *        The source file to test.
	 */
	private void doTestFile(String packageName, String qualifiedName, File file) {
		try {
			checkHeader(packageName, qualifiedName, file);
			checkComment(packageName, qualifiedName, file);
		} catch (IOException ex) {
			reportFailure(file, "Error reading file.", ex);
		}
	}

	/**
	 * File header test.
	 */
	private void checkHeader(String packageName, String qualifiedName, File file) throws IOException {
		if (isIgnored(packageName, qualifiedName)) {
			return;
		}

		// Note: The header may contain the name of a copyright holder with non-ASCII characters.
		String contents = new String(Files.readAllBytes(file.toPath()), SOURCE_ENCODING);
		checkCopyright(file, contents);

		for (Pair<String, Pattern> check : CHECKS) {
			Matcher matcher = check.getSecond().matcher(contents);
			while (matcher.find()) {
				reportFailure(file, check.getFirst() + ": '" + matcher.group() + "'.");
			}
		}
	}

	private void checkCopyright(File file, String contents) throws IOException {
		Pattern expected = _copyrightPattern != null ? _copyrightPattern
			: _copyrightHeader != null ? _copyrightHeader.pattern() : HEADER_PATTERN;
		if (expected.matcher(contents).find()) {
			return;
		}

		Matcher headerMatcher = HEADER_PATTERN.matcher(contents);
		// Note: A comment after the package declaration documents the class.
		boolean hasHeader =
			headerMatcher.lookingAt() && PACKAGE_PATTERN.matcher(contents).find(headerMatcher.end());

		if (!_repair || _copyrightPattern != null || _copyrightHeader == null) {
			String message = hasHeader ? ERR_COPYRIGHT_COMMENT : ERR_NO_COPYRIGHT;
			reportFailure(file, _repair && _copyrightPattern != null ? message + ERR_NO_REPAIR : message);
		} else if (hasHeader) {
			Matcher yearMatcher = COPYRIGHT_YEAR_PATTERN.matcher(headerMatcher.group());
			String year = yearMatcher.find() ? yearMatcher.group() : currentYear();
			repairFileComment(file, contents.substring(headerMatcher.end()), year);
		} else {
			Matcher startMatcher = javaStartPattern.matcher(contents);
			if (startMatcher.lookingAt()) {
				repairFileComment(file, contents.substring(startMatcher.end()), currentYear());
			} else {
				reportFailure(file, "Cannot repair file due to unrecognized start text.");
			}
		}
	}

	private String currentYear() {
		int currentYear = CalendarUtil.createCalendar().get(Calendar.YEAR);
		return Integer.toString(currentYear);
	}

	private void repairFileComment(File file, String source, String year) throws IOException {
		if (source.contains(UNDECODABLE)) {
			reportFailure(file, "Cannot repair file, because it is not encoded in " + SOURCE_ENCODING + ".");
			return;
		}

		System.err.println("Repairing file comment: " + file.getAbsolutePath());
		Files.writeString(file.toPath(), _copyrightHeader.toComment(year) + source, SOURCE_ENCODING);
	}

	private static final String DOC_COMMENT_START = "/**";

	/**
	 * Class comment test.
	 */
	private void checkComment(String packageName, String qualifiedName, File file) throws IOException {
		if (isIgnored(packageName, qualifiedName)) {
			return;
		}

		// handle copyright comment (including check for correct file name).
		// For a valid Copyright comment see top of this file.

		boolean deprecated = false;
		boolean noText = true;
		boolean inComment = false;
		boolean longLine = false;
		boolean multipleComments = false;
		boolean svnPropertiesFound = false;
		// handle version tag in class comment.
		// For a valid class comment see top of this class.
		try (final FileReader content = new FileReader(file)) {
			try (LineNumberReader theLineReader = new LineNumberReader(content)) {
				boolean tagFound = false;
				do {
					String theLine = theLineReader.readLine();
					if (theLine == null) {
						reportFailure(file, "Could not find class comment.");
						break;
					}
					Matcher theClassMatcher = classPattern.matcher(theLine);
					if (theClassMatcher.find()) {
						break; // Found start of class or interface
					}

					if (theLine.startsWith(DOC_COMMENT_START)) {
						if (inComment) {
							multipleComments = true;
						} else {
							inComment = true;
						}
					}

					if (inComment) {
						Matcher tagMatcher = tagPattern.matcher(theLine);
						if (tagMatcher.lookingAt()) {
							tagFound = true;

							if ("deprecated".equals(tagMatcher.group(1))) {
								deprecated = true;
							}
						}

						if (theLine.length() > maxCommentLineLength()) {
							longLine = true;
						}

						if (!tagFound) {
							if (textCommentPattern.matcher(theLine).find()) {
								noText = false;
							}
						}
						if (SVN_KEYWORDS_PATTERN.matcher(theLine).find()) {
							svnPropertiesFound = true;
						}
					}
				} while (true);
			}
		}
		boolean errorEmptyComment = shouldTestEmptyComment() && (noText && (!deprecated));
		boolean errorLongLine = shouldTestLongLines() && longLine;
		boolean errorMultipleComments = shouldTestMultipleComments() && multipleComments;
		boolean errorSvnProperties = shouldTestSvnProperties() && svnPropertiesFound;
		if (errorEmptyComment || errorLongLine || errorMultipleComments || errorSvnProperties) {
			if (errorEmptyComment) {
				reportFailure(file, ERR_EMPTY_CLASS_COMMENT);
			}
			if (errorLongLine) {
				reportFailure(file, ERR_LINES_TOO_LONG);
			}
			if (errorMultipleComments) {
				reportFailure(file, ERR_MULTIPLE_COMMENTS);
			}
			if (errorSvnProperties) {
				reportFailure(file, ERR_SVN_PROPERTIES);
			}
		}
	}

	private void reportFailure(File file, String message) {
		reportFailure(file, message, null);
	}

	private void reportFailure(File file, String message, Throwable ex) {
		_failures.add("In '" + file.getAbsolutePath() + "': " + message + (ex != null ? report(ex) : ""));
	}

	private String report(Throwable ex) {
		return ex.getClass().getName() + (ex.getMessage() != null ? " (" + ex.getMessage() + ")" : "");
	}

	/**
	 * test if the comments to all java classes are correct.
	 */
	@Override
	public void run(TestResult aResult) {
		init(AbstractBasicTestAll.MODULE_LAYOUT.getModuleDir(),
			ApplicationConfig.getInstance().getConfig(Config.class), Boolean.getBoolean(DO_REPAIR_PROPERTY));
		
		super.run(aResult);
	}

	private void init(File moduleDir, Config config, boolean repair) {
		_ignoreSet = new HashSet<>(config.getIgnore());
		CopyrightHeader configured = CopyrightHeader.parse(config.getCopyrightHeader());
		try {
			_copyrightHeader = configured != null ? configured : CopyrightHeader.defaultHeader(moduleDir);
		} catch (IOException ex) {
			throw new UncheckedIOException("Cannot read the POM of the module '" + moduleDir + "'.", ex);
		}
		_copyrightPattern = config.getCopyrightPattern();
		_repair = repair;
	}

	private void checkRepairPossible() {
		if (_repair && _copyrightPattern == null && _copyrightHeader == null) {
			_failures.add(ERR_NO_HEADER_CONFIGURED);
		}
	}

	/**
	 * Checks all files of the given source directory.
	 * 
	 * @param moduleDir
	 *        The directory with the POM of the module.
	 * @param sourceDir
	 *        The directory containing the top-level packages.
	 * @param config
	 *        The options of the check.
	 * @param repair
	 *        Whether to write the header of the module into files without it.
	 * @return The problems found (and not repaired).
	 */
	static List<String> check(File moduleDir, File sourceDir, Config config, boolean repair) {
		TestComment test = new TestComment();
		test.init(moduleDir, config, repair);
		test.checkRepairPossible();
		test.handleDirectory(sourceDir, "");
		return test._failures;
	}

	/**
	 * Whether an empty class comment should be reported as error.
	 */
	protected boolean shouldTestEmptyComment() {
		// Test is broken anyway - does not detect comments consisting solely of newlines.
		return false;
	}

	/**
	 * Whether comment lines longer than {@link #maxCommentLineLength()} should be reported as
	 * error.
	 */
	protected boolean shouldTestLongLines() {
		return false;
	}

	/**
	 * Whether multiple class documentation comments should be reported as error.
	 */
	protected boolean shouldTestMultipleComments() {
		return true;
	}

	/**
	 * Whether missing SVN properties should be reported as error.
	 */
	protected boolean shouldTestSvnProperties() {
		return true;
	}

    /** Maximum length for comment lines. */
	protected int maxCommentLineLength() {
		return 100;
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestComment.class);
	}

}


