/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.gui.layout.upload;

import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.CheckException;
import com.top_logic.layout.form.constraints.StringLengthConstraint;
import com.top_logic.layout.form.model.DataField;
import com.top_logic.layout.form.values.edit.editor.AcceptedTypesChecker;
import com.top_logic.util.Resources;

/**
 * This constraint checks with a {@link FileNameStrategy} if the corresponding 
 * field contains a valid file name.
 * 
 * @author    <a href=mailto:tdi@top-logic.com>tdi</a>
 */
public class FileNameConstraint extends StringLengthConstraint {

	private FileNameStrategy fileNameStrategy;

	/**
	 * Creates a new {@link FileNameConstraint} with the given
	 * {@link FileNameStrategy}.
	 * 
	 * @param aFileNameStrategy
	 *            A {@link FileNameStrategy} must NOT be <code>null</code>.
	 */
	public FileNameConstraint(FileNameStrategy aFileNameStrategy, int minSize, int maxSize) {
        super(minSize, maxSize);
        this.fileNameStrategy = aFileNameStrategy;
    }
	
	/**
	 * Creates a new {@link FileNameConstraint} with the given {@link FileNameStrategy}.
	 * 
	 * Filenames must not be empty and may at most be 150 character long.
	 * (The actual limit is imposed by DC_TITLE which is 150 characters long)
	 * 
	 * @param aFileNameStrategy {@link FileNameStrategy} must NOT be <code>null</code>.
	 */
	public FileNameConstraint(FileNameStrategy aFileNameStrategy) {
		this(aFileNameStrategy, 1, 150); 
	}

	/**
	 * Restricts the given field to the {@link AcceptedFileTypesConfig#getAcceptedTypes() accepted
	 * types} of the given configuration.
	 * 
	 * <p>
	 * The field is not changed, if the configuration restricts nothing.
	 * </p>
	 */
	public static void applyAcceptedTypes(DataField field, AcceptedFileTypesConfig config) {
		Set<String> acceptedTypes = StringServices.toSet(config.getAcceptedTypes(), ',');
		if (!acceptedTypes.isEmpty()) {
			AcceptedTypesChecker checker = new AcceptedTypesChecker(acceptedTypes);
			field.setFileNameConstraint(new FileNameConstraint(checker));
			field.setAcceptedTypes(checker.getAcceptedTypesAsString(true));
		}
	}

	/**
	 * Returns the file name strategy.
	 */
	public FileNameStrategy getFileNameStrategy() {
		return this.fileNameStrategy;
	}

	/**
	 * Setter for {@link #getFileNameStrategy()}.
	 *
	 * @param aFileNameStrategy The file name strategy to set.
	 */
	public void setFileNameStrategy(FileNameStrategy aFileNameStrategy) {
		this.fileNameStrategy = aFileNameStrategy;
	}
	
	/** 
	 * @see com.top_logic.layout.form.constraints.AbstractStringConstraint#checkString(java.lang.String)
	 */
	@Override
	protected boolean checkString(String aValue) throws CheckException {
		boolean lengthOK = super.checkString(aValue);
		if (!lengthOK) {
			return false;
		}

		ResKey errorMessage = this.fileNameStrategy.checkFileName(aValue);
		if (errorMessage != null) {
			throw new CheckException(Resources.getInstance().decodeMessageFromKeyWithEncodedArguments(errorMessage));
		}
		
		return true;
	}
}
