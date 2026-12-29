/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.io.binary;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.Random;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.textui.TestRunner;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.io.TestingDataStream;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.Logger;
import com.top_logic.basic.Settings;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimeTypesModule;

/**
 * Test the {@link BinaryDataFactory}.
 * 
 * @author    <a href="mailto:kha@top-logic.com">kha</a>
 */
@SuppressWarnings("javadoc")
public class TestBinaryDataFactory extends TestCase {

    public TestBinaryDataFactory(String name) {
        super(name);
    }

	/**
	 * Test creation of empty {@link BinaryData} objects through the
	 * {@link BinaryDataFactory}.
	 */
    public void testEmpty() throws IOException {
    	BinaryData bd1 = BinaryDataFactory.createBinaryData(new TestingDataStream(0), 0);
    	assertEquals(0, bd1.getSize());
		try (InputStream in1 = new TestingDataStream(0)) {
			try (InputStream in2 = bd1.getStream()) {
				assertTrue(FileUtilities.equalsStreamContents(in1, in2));
			}
		}
    }
    
    public void testHashCode() throws IOException {
		TestingBinaryData empty = new TestingBinaryData(42, 0, true);
		assertEquals(empty.getName().hashCode(), empty.hashCode());
		int contentHash = 1 | 16 | (2 | 32) << 8 | (4 | 64) << 16 | (8 | 128) << 24;
		assertEquals(31 * contentHash + BinaryData.NO_NAME.hashCode(), BinaryDataFactory.createBinaryData(new ByteArrayInputStream(new byte[] {1, 2, 4, 8, 16, 32, 64, (byte) 128}), 8).hashCode());
    }
    
    public void testChunkedLarge() throws IOException {
    	int size = 2 * BinaryDataFactory.MAX_MEMORY_SIZE;
		BinaryData binaryData = BinaryDataFactory.createBinaryData(new TestingDataStream(size, 101, 42), size);
    	assertEquals(size, binaryData.getSize());
		try (InputStream in1 = new TestingDataStream(size, size, 42)) {
			try (InputStream in2 = binaryData.getStream()) {
				assertTrue(StreamUtilities.equalsStreamContents(in1, in2));
			}
		}
    }
    
    public void testChunkedSmall() throws IOException {
    	int size = BinaryDataFactory.MAX_MEMORY_SIZE / 2;
    	BinaryData binaryData = BinaryDataFactory.createBinaryData(new TestingDataStream(size, 101, 42), size);
    	assertEquals(size, binaryData.getSize());
		assertEquals(new TestingDataStream(size, size, 42), binaryData);
	}

	private void assertEquals(TestingDataStream expected, BinaryData binaryData) throws IOException {
		try (InputStream in1 = expected) {
			try (InputStream in2 = binaryData.getStream()) {
				assertTrue(StreamUtilities.equalsStreamContents(in1, in2));
			}
		}
	}
    
	public void testNoMoreDataLarge() throws IOException {
    	doTestSize(2 * BinaryDataFactory.MAX_MEMORY_SIZE);
    }
    
	public void testNoMoreDataSmall() throws IOException {
    	doTestSize(BinaryDataFactory.MAX_MEMORY_SIZE / 2);
    }

	private void doTestSize(int size) throws IOException {
		BinaryData smallData = BinaryDataFactory.createBinaryData(new TestingDataStream(size - 1, 101, 42), size);
		assertEquals(size - 1, smallData.getSize());
		assertEquals(new TestingDataStream(size - 1, size - 1, 42), smallData);
	}
    
    /**
     * Test the main aspects of the {@link BinaryDataFactory}.
     */
    public void testMain() throws  IOException {
		Random rand = new Random(42);
        int max2 =  BinaryDataFactory.MAX_MEMORY_SIZE >> 1;
        
        BinaryData bds[] = new BinaryData[10];
        HashSet<BinaryData> bdSet = new HashSet<>(1);
        for (int i=0; i < bds.length; i++) {
            byte[] data = new byte[rand.nextInt(max2)];
            rand.nextBytes(data);
            bdSet.add(bds[i] = BinaryDataFactory.createBinaryData(new ByteArrayInputStream(data), data.length));
        }
        
        for (BinaryData bd: bds) {
            assertTrue(bdSet.contains(bd));
        }
        
    }

	/**
	 * Tests {@link BinaryDataFactory#createFileBasedBinaryData(InputStream, String, String)}.
	 */
	public void testFileBasedBinaryData() throws IOException {
		byte[] data = new byte[56];
		new Random(47).nextBytes(data);

		BinaryData bd = BinaryDataFactory.createFileBasedBinaryData(new ByteArrayInputStream(data),
			"application/myFunnyType", "bdName.dat");
		byte[] copiedData = new byte[data.length];
		try (InputStream in = bd.getStream()) {
			StreamUtilities.readFully(in, copiedData);
			assertEquals(-1, in.read());
		}
		BasicTestCase.assertEquals(data, copiedData);
		assertEquals("application/myFunnyType", bd.getContentType());
		assertEquals("bdName.dat", bd.getName());
		assertEquals(56, bd.getSize());
	}

	/**
	 * A file-based {@link BinaryData} created without a name has no name, not the name of its
	 * temporary file.
	 */
	public void testFileBasedBinaryDataWithoutName() throws IOException {
		byte[] data = new byte[56];
		new Random(47).nextBytes(data);

		BinaryData bd1 = BinaryDataFactory.createFileBasedBinaryData(new ByteArrayInputStream(data));
		BinaryData bd2 = BinaryDataFactory.createFileBasedBinaryData(new ByteArrayInputStream(data));
		assertEquals(BinaryData.NO_NAME, bd1.getName());
		assertEquals(BinaryData.NO_NAME, bd2.getName());
		assertEquals(bd1, bd2);
		assertEquals(bd1.hashCode(), bd2.hashCode());

		BinaryData typed = BinaryDataFactory.createFileBasedBinaryData(new ByteArrayInputStream(data), "text/plain");
		assertEquals(BinaryData.NO_NAME, typed.getName());

		BinaryData nullName =
			BinaryDataFactory.createFileBasedBinaryData(new ByteArrayInputStream(data), "text/plain", null);
		assertEquals(BinaryData.NO_NAME, nullName.getName());
		assertEquals(typed, nullName);

		BinaryData sized = BinaryDataFactory.createFileBasedBinaryData("text/plain", new ByteArrayInputStream(data),
			data.length);
		assertEquals(BinaryData.NO_NAME, sized.getName());
	}

	/**
	 * Without an active {@link MimeTypesModule}, a {@link BinaryData} with a content type guessed
	 * from its name has the content type {@link BinaryData#CONTENT_TYPE_OCTET_STREAM}, decided at
	 * creation.
	 */
	public void testWithNameWithoutMimeTypes() {
		assertFalse(MimeTypesModule.Module.INSTANCE.isActive());
		BinaryData bd = BinaryDataFactory.createBinaryDataWithName(new byte[] { 1, 2, 3 }, "hello.txt");
		assertEquals("hello.txt", bd.getName());
		assertEquals(BinaryData.CONTENT_TYPE_OCTET_STREAM, bd.getContentType());
	}

	/**
	 * A stream that fails leaves no temporary file behind.
	 */
	public void testFileBasedBinaryDataOfFailingStream() {
		Set<String> before = temporaryFiles();
		InputStream failing = new SequenceInputStream(new ByteArrayInputStream(new byte[100000]), new InputStream() {
			@Override
			public int read() throws IOException {
				throw new IOException("Broken on purpose.");
			}
		});
		try {
			BinaryDataFactory.createFileBasedBinaryData(failing, "text/plain", "broken.txt");
			fail("Failure expected.");
		} catch (IOException expected) {
			assertEquals("Broken on purpose.", expected.getMessage());
		}
		assertEquals(before, temporaryFiles());
	}

	private static Set<String> temporaryFiles() {
		return Set.of(Settings.getInstance().getTempDir().list());
	}

	public void testBinaryDataFromStream() throws IOException {
		byte[] data = new byte[BinaryDataFactory.MAX_MEMORY_SIZE + 1];
		ByteArrayInputStream in = new ByteArrayInputStream(data);
		BinaryData binaryData = BinaryDataFactory.createBinaryData(in, data.length, "text/plain", "myFile.txt");

		assertEquals(data.length, binaryData.getSize());
		assertEquals("text/plain", binaryData.getContentType());
		assertEquals("myFile.txt", binaryData.getName());
		BasicTestCase.assertEquals(data, StreamUtilities.readStreamContents(binaryData.getStream()));
	}
        
    /**
     * Test Trivial parts of {@link BinaryDataFactory}.
     */
	public void testTrivial() {
		BinaryDataFactory factory = new BinaryDataFactory();
		assertNotNull(factory);
    }
    
    public static Test suite() {
		return ModuleTestSetup
			.setupModule(ServiceTestSetup.createSetup(TestBinaryDataFactory.class, Settings.Module.INSTANCE));
    }
    
    public static void main(String[] args) {
        Logger.configureStdout(); // "INFO"
        TestRunner.run(suite());
    }

}

