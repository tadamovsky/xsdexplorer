package com.xsdexplorer;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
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
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

//The node text font comes from the stylesheet only. Hovering / selecting a node re-applies CSS, which must
//not change the resolved font (weight/family/size) or the size of the node.
public class TestNodeLabelFont {
    private static volatile boolean fxStarted;

    private static void ensureFx() {
        synchronized (TestNodeLabelFont.class) {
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

    private static Text findText(Node n) {
        if (n instanceof Text t) {
            return t;
        }
        if (n instanceof javafx.scene.Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                Text t = findText(c);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    private static void layout(ZoomableScrollPane sp) {
        sp.applyCss();
        sp.layout();
        sp.layout();
    }

    @Test
    public void fontStableOnAttachHoverAndSelection() throws Exception {
        ensureFx();
        onFx(() -> {
            try {
                XSModel model = new SchemaLoader().loadSchemaFile(new File("samples/simple/groups.xsd"));
                XSElementDeclaration el = model.getElementDeclaration("Employee", model.getNamespaces().item(0));
                XsdTreeView view = new XsdTreeView();
                view.setRootTerm(el, model);

                //the first label and a later-created one: they are resolved differently if font
                //initialization is inconsistent
                XsdTreeNode root = view.getRootNode();
                root.toggleExpand();
                XsdTreeNode child = (XsdTreeNode) root.childNodes().get(0);
                child.toggleExpand();
                XsdTreeNode leaf = (XsdTreeNode) child.childNodes().get(1);
                XsdTreeNode[] nodes = {root, leaf};

                //font and size resolved while measuring, before the labels are in the real scene
                Font[] measured = new Font[nodes.length];
                double[] measuredWidth = new double[nodes.length];
                for (int i = 0; i < nodes.length; i++) {
                    measured[i] = findText(nodes[i].getLabel()).getFont();
                    measuredWidth[i] = nodes[i].getLabel().prefWidth(-1);
                }
                assertEquals(measured[0], measured[1], "first and later labels use different fonts");

                ZoomableScrollPane sp = new ZoomableScrollPane(view);
                new Scene(sp, 800, 600);
                sp.getScene().getStylesheets().add(new File("src/main/resources/styles.css").toURI().toString());
                layout(sp);

                PseudoClass hover = PseudoClass.getPseudoClass("hover");
                for (int i = 0; i < nodes.length; i++) {
                    NodeLabel label = nodes[i].getLabel();
                    Text text = findText(label);
                    assertNotNull(text, "label text");

                    assertEquals(text.getFont(), measured[i], "font changed when attached to the scene");
                    assertEquals(label.prefWidth(-1), measuredWidth[i], 0.01, "label width changed on attach");
                    Bounds before = label.getLayoutBounds();

                    label.pseudoClassStateChanged(hover, true);
                    layout(sp);
                    assertEquals(text.getFont(), measured[i], "font changed on hover");
                    assertEquals(label.getLayoutBounds().getWidth(), before.getWidth(), 0.01, "width changed on hover");
                    assertEquals(label.getLayoutBounds().getHeight(), before.getHeight(), 0.01, "height changed on hover");

                    label.pseudoClassStateChanged(hover, false);
                    layout(sp);
                    assertEquals(text.getFont(), measured[i], "font changed after hover exit");

                    view.onNodeFocused(nodes[i]);
                    layout(sp);
                    assertEquals(text.getFont(), measured[i], "font changed on selection");
                    assertEquals(label.getLayoutBounds().getWidth(), before.getWidth(), 0.01, "width changed on selection");
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }
}
