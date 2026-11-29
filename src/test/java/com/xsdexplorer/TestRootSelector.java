package com.xsdexplorer;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.io.File;
import java.net.URI;

import org.apache.xerces.impl.xs.XSLoaderImpl;
import org.apache.xerces.xs.XSElementDeclaration;
import org.apache.xerces.xs.XSModel;
import org.testng.annotations.Test;

import com.xsdexplorer.loader.RootSelector;

public class TestRootSelector {


	@Test
	public void testSelectorFHIR() {
		runTest("samples/FHIR/big/bundle.xsd", "StructureDefinition"); //1115
	}
	
	@Test
	//all top nodes in cycle so many other correct answers 
	public void testSelectorFHIRSingle() {
		runTest("samples/FHIR/single/fhir-single.xsd", "List"); //5838
	}
	
	
	@Test
	public void testSelectorRecType() {
		runTest("samples/ddex/release-notification.xsd", "NewReleaseMessage"); //703
	}

    @Test
    public void testSTAR5() {
        runTest("samples/big_STAR5/ProcessRepairOrder.xsd", "ProcessRepairOrder"); //1105
    }
    
	@Test
	public void testSelectorComplexContent() {
		XSModel model = loadSchema("samples/complexContent/anonExtension.xsd");
		RootSelector rs = new RootSelector(model);
		XSElementDeclaration el = rs.selectRoot();
		System.out.println(el);
	}
	
	
	
    @Test
    public void testRecursiveNamedTypeInAnonymous() {
        runRecursionTest("samples/rec/simpleRec.xsd", "locale", true);
    }

    @Test
    public void testRecursiveDirectElementRef() {
        runRecursionTest("samples/rec/recElement.xsd", "section", true);
    }

    @Test
    public void testRecursiveThroughExtension() {
        runRecursionTest("samples/rec/recExt.xsd", "e1", true);
    }

    @Test
    public void testRecursionElsewhereDoesNotCount() {
        runRecursionTest("samples/rec/recType.xsd", "a", false);
    }

    @Test
    public void testSharedElementIsNotRecursion() {
        runRecursionTest("samples/simple/globalRefs3.xsd", "Person", false);
    }

    @Test
    public void testExtensionIsNotRecursion() {
        XSModel model = loadSchema("samples/complexContent/anonExtension.xsd");
        RootSelector rs = new RootSelector(model);
        rs.selectRoot();
        assertFalse(rs.isRecursive());
        assertTrue(rs.getRootMessage().endsWith("is recursive: false)"), rs.getRootMessage());
    }

    @Test
    public void testRestrictionRemovingRecursionIsNotRecursive() {
        runRecursionTest("samples/rec/restrictionDropsRec.xsd", "dropped", false);
    }

    @Test
    public void testRestrictionKeepingRecursionIsRecursive() {
        runRecursionTest("samples/rec/restrictionKeepsRec.xsd", "kept", true);
    }

    @Test
    public void testMutualRecursionBelowRoot() {
        runRecursionTest("samples/rec/mutualRec.xsd", "wrapper", true);
    }

    @Test
    public void testRepeatedSelectionIsStable() {
        XSModel model = loadSchema("samples/rec/simpleRec.xsd");
        RootSelector rs = new RootSelector(model);
        rs.selectRoot();
        String first = rs.getRootMessage();
        rs.selectRoot();
        assertEquals(rs.getRootMessage(), first);
    }

    private void runRecursionTest(String file, String expected, boolean recursive) {
        XSModel model = loadSchema(file);
        RootSelector rs = new RootSelector(model);
        XSElementDeclaration el = rs.selectRoot();
        assertEquals(el.getName(), expected);
        assertEquals(rs.isRecursive(), recursive);
        assertTrue(rs.getRootMessage().contains("is recursive: " + recursive), rs.getRootMessage());
    }

	private void runTest(String file, String expected) {
		XSModel model = loadSchema(file);
		RootSelector rs = new RootSelector(model);
		XSElementDeclaration el = rs.selectRoot();
		System.out.println(el);
		assertEquals(el.getName(), expected);
	}
	
    private XSModel loadSchema(String file)  {
    	URI uri = new File(file).getAbsoluteFile().toURI();
		XSLoaderImpl loader = new XSLoaderImpl();
		XSModel model = loader.loadURI(uri.getRawPath());
		return model;
    }	
}
