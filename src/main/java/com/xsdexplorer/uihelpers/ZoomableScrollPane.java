package com.xsdexplorer.uihelpers;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

//https://stackoverflow.com/questions/39827911/javafx-8-scaling-zooming-scrollpane-relative-to-mouse-position
public class ZoomableScrollPane extends ScrollPane {
    private final DoubleProperty scaleValue = new SimpleDoubleProperty(1.0);
    private double zoomIntensity = 0.02;
    private Node target;
    private Node zoomNode;
    private VBox contentBox;
    //must exceed how far any node effect (selection shadow) reaches beyond the diagram, at scale 1
    private static final double EFFECT_MARGIN = 16;
    private final Rectangle boundsGuard = new Rectangle();

    public ZoomableScrollPane(Node target) {
        super();
        this.target = target;
        boundsGuard.setFill(Color.TRANSPARENT);
        boundsGuard.setMouseTransparent(true);
        boundsGuard.setFocusTraversable(false);
        this.zoomNode = new Group(boundsGuard, target);
        setContent(outerNode(zoomNode));
        contentBox = (VBox) getContent();
        setFocusTraversable(false);
        scaleValue.addListener((obs, oldV, newV) -> {
            updateScale();
            updateBoundsGuard();
        });
        target.layoutBoundsProperty().addListener((obs, oldV, newV) -> updateBoundsGuard());
        updateBoundsGuard();
    }

    /**
     * The size of the zoom Group (which is centered in the viewport) is the union of the bounds of its children,
     * and a node's bounds include its visual effects. A selection drop shadow reaching past the diagram's
     * edge would therefore resize the Group and make the whole diagram jump. The transparent guard rectangle
     * always covers the effect-free diagram bounds plus a margin larger than any shadow, so the Group's size
     * does not depend on effects.
     */
    private void updateBoundsGuard() {
        Bounds b = target.localToParent(target.getLayoutBounds());
        double margin = EFFECT_MARGIN * scaleValue.get(); //effects are scaled together with the target
        boundsGuard.setX(b.getMinX() - margin);
        boundsGuard.setY(b.getMinY() - margin);
        boundsGuard.setWidth(b.getWidth() + 2 * margin);
        boundsGuard.setHeight(b.getHeight() + 2 * margin);
    }

    @Override
    protected void layoutChildren() {
        updateBoundsGuard(); //in sync with the current layout pass, not one pass behind
        super.layoutChildren();
    }

    @Override
    public void requestFocus() {
        //prevent focus steal
        //System.out.println();
    }
    
    private Node outerNode(Node node) {
        Node outerNode = centeredNode(node);
        outerNode.setOnScroll(e -> {
        	if (e.isControlDown()) {
        		e.consume();
        		onScroll(e.getTextDeltaY(), new Point2D(e.getX(), e.getY()));
        	}
        });
        return outerNode;
    }

    private Node centeredNode(Node node) {
        VBox vBox = new VBox(node);
        vBox.setAlignment(Pos.CENTER);
        return vBox;
    }

    /**
     * Turns the implicit vertical centering of the content (used while the diagram is smaller than the
     * viewport) into an explicit top padding, so the content no longer moves when its size changes.
     * Visually a no-op at the time of the call.
     */
    public void pinContentPosition() {
        if (contentBox.getAlignment() == Pos.TOP_LEFT) {
            return;
        }
        contentBox.applyCss();
        contentBox.layout();
        double offsetY = zoomNode.getBoundsInParent().getMinY();
        double offsetX = zoomNode.getBoundsInParent().getMinX();
        contentBox.setAlignment(Pos.TOP_LEFT);
        contentBox.setPadding(new Insets(Math.max(0, offsetY), 0, 0, Math.max(0, offsetX)));
        layout();
    }

    /** Moves the content down (dy > 0) or up (dy < 0) by changing the top padding; cannot go above 0. */
    public void shiftContentVertically(double dy) {
        Insets in = contentBox.getPadding();
        contentBox.setPadding(new Insets(Math.max(0, in.getTop() + dy), in.getRight(), in.getBottom(), in.getLeft()));
    }

    /** Restores the default centered content layout. */
    public void resetContentPosition() {
        contentBox.setAlignment(Pos.CENTER);
        contentBox.setPadding(Insets.EMPTY);
    }

    public DoubleProperty scaleValueProperty() {
        return scaleValue;
    }

    public void setScaleValue(double newScale) {
        scaleValue.set(Math.max(0.20, Math.min(3.0, newScale)));
        this.layout();
    }

    public void zoomToFit() {
        Bounds contentBounds = target.getLayoutBounds();
        Bounds viewport = getViewportBounds();
        if (contentBounds.getWidth() <= 0 || contentBounds.getHeight() <= 0
                || viewport.getWidth() <= 0 || viewport.getHeight() <= 0) {
            return;
        }
        resetContentPosition();
        double pad = 16.0;
        // boundsGuard adds (2 * EFFECT_MARGIN * scale) to zoomNode's layout size
        double fullWidth = contentBounds.getWidth() + 2 * EFFECT_MARGIN;
        double fullHeight = contentBounds.getHeight() + 2 * EFFECT_MARGIN;
        double scaleX = Math.max(0.20, (viewport.getWidth() - pad) / fullWidth);
        double scaleY = Math.max(0.20, (viewport.getHeight() - pad) / fullHeight);
        setScaleValue(Math.min(1.5, Math.min(scaleX, scaleY)));
        setHvalue(getHmin());
        setVvalue(getVmin() + 0.5 * (getVmax() - getVmin()));
    }

    private void updateScale() {
        target.setScaleX(scaleValue.get());
        target.setScaleY(scaleValue.get());
    }

    private void onScroll(double wheelDelta, Point2D mouseInContent) {
        if (wheelDelta == 0) {
            return;
        }
        double oldScale = scaleValue.get();
        double newScale = Math.max(0.20, Math.min(3.0, oldScale * Math.exp(wheelDelta * zoomIntensity)));
        if (Math.abs(newScale - oldScale) < 1e-9) {
            return; // already at 20% or 300% limit — do not pan
        }

        Bounds viewport = getViewportBounds();
        Bounds oldContentBounds = contentBox.getLayoutBounds();
        double oldRangeX = Math.max(0.0, oldContentBounds.getWidth() - viewport.getWidth());
        double oldRangeY = Math.max(0.0, oldContentBounds.getHeight() - viewport.getHeight());

        double hSpan = getHmax() - getHmin();
        double vSpan = getVmax() - getVmin();
        double oldHRatio = hSpan > 0 ? (getHvalue() - getHmin()) / hSpan : 0.0;
        double oldVRatio = vSpan > 0 ? (getVvalue() - getVmin()) / vSpan : 0.0;

        // Cursor position relative to the visible viewport top-left
        double viewportMouseX = mouseInContent.getX() - oldHRatio * oldRangeX;
        double viewportMouseY = mouseInContent.getY() - oldVRatio * oldRangeY;

        // Exact diagram coordinate under the cursor prior to scaling
        Point2D pointInTarget = target.parentToLocal(zoomNode.parentToLocal(mouseInContent));

        scaleValue.set(newScale);
        this.layout(); // refresh contentBox padding/centering, boundsGuard, and scroll ranges

        // Where that same diagram point now sits inside contentBox
        Point2D newPointInContent = zoomNode.localToParent(target.localToParent(pointInTarget));
        Bounds newViewport = getViewportBounds();
        Bounds newContentBounds = contentBox.getLayoutBounds();
        double newRangeX = newContentBounds.getWidth() - newViewport.getWidth();
        double newRangeY = newContentBounds.getHeight() - newViewport.getHeight();

        if (newRangeX > 0) {
            double hRatio = Math.max(0.0, Math.min(1.0, (newPointInContent.getX() - viewportMouseX) / newRangeX));
            setHvalue(getHmin() + hRatio * hSpan);
        } else {
            setHvalue(getHmin());
        }

        if (newRangeY > 0) {
            double vRatio = Math.max(0.0, Math.min(1.0, (newPointInContent.getY() - viewportMouseY) / newRangeY));
            setVvalue(getVmin() + vRatio * vSpan);
        } else {
            setVvalue(getVmin());
        }
    }

    public void centerNodeInScrollPane(Node node) {
        if (node == null || node.getScene() == null || contentBox.getScene() == null) {
            return;
        }
        this.layout();

        Bounds nodeInScene = node.localToScene(node.getLayoutBounds());
        Bounds nodeInContent = contentBox.sceneToLocal(nodeInScene);
        Bounds contentBounds = contentBox.getLayoutBounds();
        Bounds viewport = getViewportBounds();

        double rangeX = contentBounds.getWidth() - viewport.getWidth();
        if (rangeX > 0) {
            double centerX = (nodeInContent.getMinX() + nodeInContent.getMaxX()) / 2.0 - contentBounds.getMinX();
            double hRatio = Math.max(0.0, Math.min(1.0, (centerX - 0.5 * viewport.getWidth()) / rangeX));
            setHvalue(getHmin() + hRatio * (getHmax() - getHmin()));
        }

        double rangeY = contentBounds.getHeight() - viewport.getHeight();
        if (rangeY > 0) {
            double centerY = (nodeInContent.getMinY() + nodeInContent.getMaxY()) / 2.0 - contentBounds.getMinY();
            double vRatio = Math.max(0.0, Math.min(1.0, (centerY - 0.5 * viewport.getHeight()) / rangeY));
            setVvalue(getVmin() + vRatio * (getVmax() - getVmin()));
        }
    }
}
