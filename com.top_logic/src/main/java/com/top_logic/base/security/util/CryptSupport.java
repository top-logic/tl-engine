/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.security.util;

import com.top_logic.basic.StringServices;


/**
 * Encrypts and decrypts messages using the configured message coder.
 *
 * @author    <a href="mailto:mga@top-logic.com">Michael G&auml;nsler</a>
 */
public class CryptSupport {

	private static final CryptSupport INSTANCE = new CryptSupport();

	/**
	 * The coder for messages.
	 *
	 * <p>
	 * It loads its key with the first message, so that the class can be used in a setup without the
	 * application's files as long as nothing is encrypted.
	 * </p>
	 */
	private final MessageCoder _coder = new RSA();

	private CryptSupport() {
		// Singleton constructor.
    }

    /**
     * Encode the given message. If the given message is null, null will be
     * returned. The key will be taken from the defined key pair in this
     * instance.
     *
     * <p>
     * The message is encoded as a number, therefore leading U+0000 characters
     * are not preserved: {@link #decodeString(String)} returns the message
     * without them. The message is encrypted in its UTF-8 representation,
     * therefore an unpaired surrogate character is decoded as '?'.
     * </p>
     *
     * @param    aMessage      The message to be encoded.
     * @return   The encoded message.
     */
    public String encodeString (String aMessage) {
        if (StringServices.isEmpty(aMessage)) {
            return aMessage;    // Catches null and ""
        }
        
        return (_coder.encodeString (aMessage));
    }

    /**
     * Decode the given message. If the given message is null, null will be
     * returned. The key will be taken from the defined key pair in this
     * instance.
     *
     * @param    aMessage      The message to be decoded.
     * @return   The decoded message.
     */
    public String decodeString (String aMessage) {
        if (StringServices.isEmpty(aMessage)) {
            return aMessage; // Cathes null and ""
        }
        
        return (_coder.decodeString (aMessage));
    }

    /**
     * Encode the given message using the given key. If the given message is
     * null, null will be returned.
     *
     * <p>
     * Leading U+0000 characters and unpaired surrogates are not preserved, see
     * {@link #encodeString(String)}.
     * </p>
     *
     * @param    aKey          The public key to be used for encoding.
     * @param    aMessage      The message to be encoded.
     * @return   The encoded message.
     */
    public String encodeString (Object aKey, String aMessage) {
        if (StringServices.isEmpty(aMessage)) {
            return aMessage; // Cathes null and ""
        }
        
        return (_coder.encodeString (aKey, aMessage));
    }

    /**
     * Decode the given message using the given key. If the given message is
     * null, null will be returned.
     *
     * @param    aKey          The private key to be used for decoding.
     * @param    aMessage      The message to be decoded.
     * @return   The decoded message.
     */
    public String decodeString (Object aKey, String aMessage) {
        if (StringServices.isEmpty(aMessage)) {
            return aMessage; // Catches null and ""
        }
        
        return (_coder.decodeString (aKey, aMessage));
    }

    /**
     * Returns the only instance of this class.
     *
     * @return    The only instance of this class.
     */
    public static CryptSupport getInstance () {
		return INSTANCE;
    }

}
