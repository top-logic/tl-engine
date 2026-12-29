/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.provider.label;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.layout.provider.label.FileSizeLabelProvider;
import com.top_logic.mig.html.HTMLFormatter;

/**
 * {@link BasicTestCase} for {@link FileSizeLabelProvider}.
 * 
 * @author <a href="mailto:sts@top-logic.com">Stefan Steinert</a>
 */
public class TestFileSizeLabelProvider extends BasicTestCase {

	@SuppressWarnings("javadoc")
	public void testUseNoUnitPrefix() {
		long size = 1023; // B
		String expectedSizeLabel = "1023 B";
		String actualSizeLabel = FileSizeLabelProvider.INSTANCE.getLabel(size);
		assertEquals(expectedSizeLabel, actualSizeLabel);
	}

	@SuppressWarnings("javadoc")
	public void testUseKiloPrefix() {
		long size = 3 * 1024; // 3 KB
		String expectedSizeLabel = "3 KB";
		String actualFileSizeLabel = FileSizeLabelProvider.INSTANCE.getLabel(size);
		assertEquals(expectedSizeLabel, actualFileSizeLabel);
	}

	/**
	 * A size that is exactly a power of the unit base is shown in that unit, so a limit of one
	 * megabyte reads "1 MB", not "1024 KB".
	 */
	public void testExactMultipleUsesNextPrefix() {
		assertEquals("1 KB", FileSizeLabelProvider.INSTANCE.getLabel(1024L));
		assertEquals("1 MB", FileSizeLabelProvider.INSTANCE.getLabel(1024L * 1024));
		assertEquals("5 MB", FileSizeLabelProvider.INSTANCE.getLabel(5L * 1024 * 1024));
	}

	@SuppressWarnings("javadoc")
	public void testDefaultTwoMaxFractionDigits() {
		long size = 3 * 1024 + 112; // ~3,109 KB
		String expectedSizeLabel = getFormat().format(3.11) + " KB";
		String actualSizeLabel = FileSizeLabelProvider.INSTANCE.getLabel(size);
		assertEquals(expectedSizeLabel, actualSizeLabel);
	}

	@SuppressWarnings("javadoc")
	public void testZeroBytesForNull() {
		String expectedSizeLabel = "0 B";
		String actualSizeLabel = FileSizeLabelProvider.INSTANCE.getLabel(null);
		assertEquals(expectedSizeLabel, actualSizeLabel);
	}

	@SuppressWarnings("javadoc")
	public void testExceedMaximumUnitPrefix() {
		long size = 3L * 1024 * 1024 * 1024 * 1024 * 1024 * 1024; // 3 EB
		String expectedSizeLabel = getFormat().format(3072) + " PB";
		String actualSizeLabel = FileSizeLabelProvider.INSTANCE.getLabel(size);
		assertEquals(expectedSizeLabel, actualSizeLabel);
	}

	/**
	 * One instance writes the number in the language of the current user, whoever used it first.
	 */
	public void testFormatOfCurrentUser() throws Exception {
		// Both orders, independent of the first use of the shared instance by another test.
		for (Locale first : new Locale[] { Locale.ENGLISH, Locale.GERMAN }) {
			Locale second = first == Locale.ENGLISH ? Locale.GERMAN : Locale.ENGLISH;
			FileSizeLabelProvider fresh = new FileSizeLabelProvider(0, 2, " ");
			for (FileSizeLabelProvider provider : new FileSizeLabelProvider[] { FileSizeLabelProvider.INSTANCE,
				fresh }) {
				assertLabel(provider, first);
				assertLabel(provider, second);
				assertLabel(provider, first);
			}
		}
	}

	private static void assertLabel(FileSizeLabelProvider provider, Locale locale) throws Exception {
		executeInLocale(locale, () -> assertEquals(locale == Locale.ENGLISH ? "97.66 KB" : "97,66 KB",
			provider.getLabel(100000L)));
	}

	/**
	 * A given format is used for every user, and a later change of it has no effect.
	 */
	public void testGivenFormat() throws Exception {
		DecimalFormat format = new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
		FileSizeLabelProvider provider = new FileSizeLabelProvider(format, "_");
		format.applyPattern("0.000");
		executeInLocale(Locale.GERMAN, () -> assertEquals("97.7_KB", provider.getLabel(100000L)));
	}

	private NumberFormat getFormat() {
		NumberFormat format = (NumberFormat) HTMLFormatter.getInstance().getNumberFormat().clone();
		format.setMinimumFractionDigits(0);
		format.setMaximumFractionDigits(2);
		return format;
	}

	@SuppressWarnings("javadoc")
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestFileSizeLabelProvider.class);
	}

}
