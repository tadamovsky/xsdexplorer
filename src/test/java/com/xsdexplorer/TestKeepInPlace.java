package com.xsdexplorer;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.xerces.xs.XSElementDeclaration;
import org.apache.xerces.xs.XSModel;
import org.testng.annotations.Test;

import com.xsdexplorer.loader.SchemaLoader;
import com.xsdexplorer.uihelpers.ZoomableScrollPane;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;

public class TestKeepInPlace {
    private static volatile boolean fxStarted;

    private static void ensureFx() {
        synchronized (TestKeepInPlace.class) {
            if (!fxStarted) {
                try { Platform.startup(() -> {}); } catch (IllegalStateException e) { }
                fxStarted = true;
            }
        }
    }

    private void onFx(Runnable r) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> err = new AtomicReference<>();
        Platform.runLater(() -> {
            try { r.run(); } catch (Throwable t) { err.set(t); } finally { latch.countDown(); }
        });
        if (!latch.await(60, TimeUnit.SECONDS)) fail("timeout");
        if (err.get() != null) {
            if (err.get() instanceof AssertionError ae) throw ae;
            throw new RuntimeException(err.get());
        }
    }

    private static void layoutAll(ScrollPane sp) {
        sp.applyCss();
        sp.layout();
        sp.layout();
    }

    private static Bounds pos(XsdTreeNode n) {
        return n.getLabel().localToScene(n.getLabel().getLayoutBounds());
    }

    private static ZoomableScrollPane setup(XsdTreeView view, double w, double h, double scale) {
        ZoomableScrollPane sp = new ZoomableScrollPane(view);
        sp.setPadding(new Insets(XsdTreeView.VSPACE, 16, 0, 16));
        sp.setFitToHeight(true);
        sp.setScaleValue(scale);
        new Scene(sp, w, h);
        sp.getScene().getStylesheets().add(new File("src/main/resources/styles.css").toURI().toString());
        layoutAll(sp);
        return sp;
    }

    private XsdTreeView load(String file, String root) throws Exception {
        XSModel model = new SchemaLoader().loadSchemaFile(new File(file));
        XSElementDeclaration el = model.getElementDeclaration(root, model.getNamespaces().item(0));
        XsdTreeView view = new XsdTreeView();
        view.setRootTerm(el, model);
        return view;
    }

    private void checkSequence(double w, double h, double scale) throws Exception {
        ensureFx();
        onFx(() -> {
            try {
                XsdTreeView view = load("samples/simple/groups.xsd", "Employee");
                ZoomableScrollPane sp = setup(view, w, h, scale);
                XsdTreeNode root = view.getRootNode();

                // expand root (click on +), root label must not move
                Bounds b0 = pos(root);
                view.keepInPlace(root.getLabel(), root::toggleExpand);
                layoutAll(sp);
                Bounds b1 = pos(root);
                assertEquals(b1.getMinX(), b0.getMinX(), 1.0, "root X after expand");
                assertEquals(b1.getMinY(), b0.getMinY(), 1.0, "root Y after expand");

                // expand nested group
                XsdTreeNode rec = (XsdTreeNode) root.childNodes().get(0);
                Bounds r0 = pos(rec);
                view.keepInPlace(rec.getLabel(), rec::toggleExpand);
                layoutAll(sp);
                Bounds r1 = pos(rec);
                assertEquals(r1.getMinX(), r0.getMinX(), 1.0, "nested X after expand");
                assertEquals(r1.getMinY(), r0.getMinY(), 1.0, "nested Y after expand");

                // expand a deeper node
                XsdTreeNode contact = (XsdTreeNode) rec.childNodes().get(1);
                Bounds c0 = pos(contact);
                view.keepInPlace(contact.getLabel(), contact::toggleExpand);
                layoutAll(sp);
                Bounds c1 = pos(contact);
                assertEquals(c1.getMinX(), c0.getMinX(), 1.0, "deep X after expand");
                assertEquals(c1.getMinY(), c0.getMinY(), 1.0, "deep Y after expand");

                // collapse it again
                view.keepInPlace(contact.getLabel(), contact::toggleExpand);
                layoutAll(sp);
                Bounds c2 = pos(contact);
                assertEquals(c2.getMinX(), c0.getMinX(), 1.0, "deep X after collapse");
                assertEquals(c2.getMinY(), c0.getMinY(), 1.0, "deep Y after collapse");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    //viewport is narrow and tall enough that expanding makes a horizontal scrollbar appear, and the view
    //starts out scrolled, so both scroll axes and the viewport-resize feedback are exercised
    @Test
    public void scrollbarAppearsAndAlreadyScrolled() throws Exception {
        ensureFx();
        onFx(() -> {
            try {
                XsdTreeView view = load("samples/simple/groups.xsd", "Employee");
                ZoomableScrollPane sp = setup(view, 260, 150, 1.0);
                XsdTreeNode root = view.getRootNode();
                view.keepInPlace(root.getLabel(), root::toggleExpand);
                layoutAll(sp);
                XsdTreeNode rec = (XsdTreeNode) root.childNodes().get(0);
                view.keepInPlace(rec.getLabel(), rec::toggleExpand);
                layoutAll(sp);
                assertTrue(sp.getContent().getLayoutBounds().getWidth() > sp.getViewportBounds().getWidth(), "horizontal scroll expected");
                sp.setHvalue(0.5);
                sp.setVvalue(0.5);
                layoutAll(sp);

                XsdTreeNode contact = (XsdTreeNode) rec.childNodes().get(1);
                Bounds c0 = pos(contact);
                view.keepInPlace(contact.getLabel(), contact::toggleExpand);
                layoutAll(sp);
                Bounds c1 = pos(contact);
                assertEquals(c1.getMinX(), c0.getMinX(), 1.0, "X after expand");
                assertEquals(c1.getMinY(), c0.getMinY(), 1.0, "Y after expand");

                view.keepInPlace(contact.getLabel(), contact::toggleExpand);
                layoutAll(sp);
                Bounds c2 = pos(contact);
                assertEquals(c2.getMinX(), c0.getMinX(), 1.0, "X after collapse");
                assertEquals(c2.getMinY(), c0.getMinY(), 1.0, "Y after collapse");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    public void largeViewport() throws Exception { checkSequence(1200, 800, 1.0); }

    @Test
    public void shortViewport() throws Exception { checkSequence(300, 110, 1.0); }

    @Test
    public void shortViewportZoomed() throws Exception { checkSequence(300, 110, 1.5); }
}
