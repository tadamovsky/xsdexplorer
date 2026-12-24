package com.xsdexplorer;

import static org.testng.Assert.assertEquals;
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
import javafx.scene.Scene;

//Selecting a node adds a drop shadow that extends past the node. That visual effect must not change the
//diagram's layout bounds, otherwise the centered diagram jumps depending on which node (top / bottom) is selected.
public class TestSelectionShift {
    private static volatile boolean fxStarted;

    private static void ensureFx() {
        synchronized (TestSelectionShift.class) {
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

    private static void layout(ZoomableScrollPane sp) {
        sp.applyCss();
        sp.layout();
        sp.layout();
    }

    private static Bounds pos(XsdTreeNode n) {
        return n.getLabel().localToScene(n.getLabel().getLayoutBounds());
    }

    private void check(double scale) throws Exception {
        ensureFx();
        onFx(() -> {
            try {
                XSModel model = new SchemaLoader().loadSchemaFile(new File("samples/simple/groups.xsd"));
                XSElementDeclaration el = model.getElementDeclaration("Employee", model.getNamespaces().item(0));
                XsdTreeView view = new XsdTreeView();
                view.setRootTerm(el, model);
                ZoomableScrollPane sp = new ZoomableScrollPane(view);
                sp.setScaleValue(scale);
                new Scene(sp, 1200, 800);
                sp.getScene().getStylesheets().add(new File("src/main/resources/styles.css").toURI().toString());

                XsdTreeNode root = view.getRootNode();
                root.toggleExpand();
                XsdTreeNode group = (XsdTreeNode) root.childNodes().get(0);
                group.toggleExpand();
                layout(sp);

                XsdTreeNode top = (XsdTreeNode) group.childNodes().get(0);
                XsdTreeNode bottom = (XsdTreeNode) group.childNodes().get(group.childNodes().size() - 1);

                view.onNodeFocused(root); //something selected that is neither the top nor the bottom node
                layout(sp);
                Bounds base = pos(root);
                Bounds contentBase = sp.getContent().getLayoutBounds();

                view.onNodeFocused(top);
                layout(sp);
                Bounds withTop = pos(root);
                assertEquals(withTop.getMinX(), base.getMinX(), 0.01, "diagram X shifted when the top node is selected");
                assertEquals(withTop.getMinY(), base.getMinY(), 0.01, "diagram Y shifted when the top node is selected");

                view.onNodeFocused(bottom);
                layout(sp);
                Bounds withBottom = pos(root);
                assertEquals(withBottom.getMinX(), base.getMinX(), 0.01, "diagram X shifted when the bottom node is selected");
                assertEquals(withBottom.getMinY(), base.getMinY(), 0.01, "diagram Y shifted when the bottom node is selected");
                assertEquals(sp.getContent().getLayoutBounds().getHeight(), contentBase.getHeight(), 0.01, "content size changed");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    public void noShiftAtNormalZoom() throws Exception { check(1.0); }

    @Test
    public void noShiftZoomedIn() throws Exception { check(1.5); }

    @Test
    public void noShiftZoomedOut() throws Exception { check(0.5); }
}
