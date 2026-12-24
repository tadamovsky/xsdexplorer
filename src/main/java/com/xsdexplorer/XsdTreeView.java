package com.xsdexplorer;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.apache.xerces.xs.XSAttributeUse;
import org.apache.xerces.xs.XSConstants;
import org.apache.xerces.xs.XSElementDeclaration;
import org.apache.xerces.xs.XSModel;
import org.apache.xerces.xs.XSModelGroup;
import org.apache.xerces.xs.XSModelGroupDefinition;
import org.apache.xerces.xs.XSObject;

import com.xsdexplorer.uihelpers.Utils;
import com.xsdexplorer.uihelpers.ZoomableScrollPane;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;

public class XsdTreeView extends Pane  {
    public static final double VSPACE = 18;
    public static final int MAX_DIAGRAM_NODES = 2000;
    //keepInPlace: a second pass is only needed if the first correction changed the layout (scrollbar toggled);
    //residuals up to half a pixel are pixel-snapping noise that cannot be corrected, so they count as in place
    private static final int MAX_KEEP_PASSES = 3;
    private static final double KEEP_TOLERANCE = 0.5;
    
    //type rect:
    //for single child node:
    //starts on edge end, add TYPE_H_ADD/2, child,  add TYPE_H_ADD/2
    //for multi child:
    //starts on edge end, add TYPE_H_ADD/2, vLine, edge, children, add TYPE_H_ADD/2
    private static final double TYPE_H_ADD = 18; //add 
    
    private boolean metricsDirty = true;
    private XSModel model;
    private TreeNodeControl root;
    private XsdTreeNode rootNode;
    private Options options = new Options();
    private int nodeCount = 0;
    private ContextMenu contextMenu = new ContextMenu();
    private Consumer<Object> onNodeFocused;
    private Consumer<TreeNodeControl> onNodeExpanded;
    private final ObjectProperty<XsdTreeNode> focusedTreeNode = new SimpleObjectProperty<>();
    private Region activeSelectedRegion;
    private LinkedList<XSObject> navQueue = new LinkedList<>();
    private LinkedList<XSObject> forwardQueue = new LinkedList<>();
    private boolean navigatingHistory = false;
    private final BooleanProperty canNavigateBack = new SimpleBooleanProperty(false);
    private final BooleanProperty canNavigateForward = new SimpleBooleanProperty(false);
    //lazily-built identity map: a referenced global group's shared XSModelGroup -> its definition
    private Map<XSModelGroup, XSModelGroupDefinition> modelGroupDefs;
    
    public static class Options {
        BooleanProperty showAttributes = new SimpleBooleanProperty(true);
        BooleanProperty showAnnotations = new SimpleBooleanProperty(true);
        BooleanProperty showTypes = new SimpleBooleanProperty(true);
    }

    public XsdTreeView() {
        options.showAnnotations.addListener((o, oldV, newV) -> reset());
        options.showTypes.addListener((o, oldV, newV) -> reset());
        options.showAttributes.addListener((o, oldV, newV) -> reset());
        
        MenuItem menuItem1 = new MenuItem("Open with external editor");
        menuItem1.setOnAction(e -> {
              MenuItem source = (MenuItem) e.getTarget();
              ContextMenu popup = source.getParentPopup();
              if (popup != null) {
                  Node ownerNode = popup.getOwnerNode();
                  if (ownerNode instanceof NodeLabel nodeLabel) {
                      nodeLabel.getXsdTreeNode().onOpenExternalEditor();
                  }
              }
        });
        MenuItem copyXpathItem = new MenuItem("Copy XPath");
        copyXpathItem.setOnAction(e -> {
            MenuItem source = (MenuItem) e.getTarget();
            ContextMenu popup = source.getParentPopup();
            if (popup != null) {
                Node ownerNode = popup.getOwnerNode();
                if (ownerNode instanceof NodeLabel nodeLabel) {
                    String xpath = nodeLabel.getXsdTreeNode().getXpath();
                    Utils.clipboardCopy(xpath);
                }
            }
        });
          
        contextMenu.getItems().addAll(menuItem1, copyXpathItem);
        

        
    }
    
    public double getElementNodeHeight() {
        return rootNode.getLabelHeight();
    }
    
    public void setRootTerm(XSObject term, XSModel model) {
        if (this.model != model) {
            navQueue.clear();
            forwardQueue.clear();
            modelGroupDefs = null;
            this.model = model;
        }
        else if (!navigatingHistory && rootNode != null && term != null && term != rootNode.getTerm()) {
            if (navQueue.size() > 30) {
                navQueue.removeFirst();
            }
            navQueue.add(rootNode.getTerm());
            forwardQueue.clear();
        }
        updateHistoryFlags();
        if (findScrollPane() instanceof ZoomableScrollPane zsp) {
            zsp.resetContentPosition();
        }
        getChildren().clear();
        clearSelectedRegion();
        nodeCount = 0;
        if (term != null) {
            rootNode = new XsdTreeNode(term, this);
            if (!rootNode.getSubstGroup().isEmpty()) {
                root = new DummyRootNode(rootNode);
            }
            else {
                root = rootNode;
            }
            rootNode.getLabel().requestFocus();
            onNodeFocused(rootNode);
        } else {
            root = rootNode = null;
            focusedTreeNode.set(null);
        }
    }

    public void navigateBack() {
        if (navQueue.isEmpty() || model == null) {
            return;
        }
        if (rootNode != null) {
            forwardQueue.addLast(rootNode.getTerm());
        }
        XSObject prev = navQueue.removeLast();
        navigatingHistory = true;
        try {
            setRootTerm(prev, model);
        } finally {
            navigatingHistory = false;
            updateHistoryFlags();
        }
    }

    public void navigateForward() {
        if (forwardQueue.isEmpty() || model == null) {
            return;
        }
        if (rootNode != null) {
            navQueue.addLast(rootNode.getTerm());
        }
        XSObject next = forwardQueue.removeLast();
        navigatingHistory = true;
        try {
            setRootTerm(next, model);
        } finally {
            navigatingHistory = false;
            updateHistoryFlags();
        }
    }

    private void updateHistoryFlags() {
        canNavigateBack.set(!navQueue.isEmpty());
        canNavigateForward.set(!forwardQueue.isEmpty());
    }

    public BooleanProperty canNavigateBackProperty() { return canNavigateBack; }
    public BooleanProperty canNavigateForwardProperty() { return canNavigateForward; }
    
    public XSElementDeclaration getRootElementDecl() {
        if (rootNode == null || !rootNode.isElement())
            return null;
        return rootNode.element();
    }

    public XsdTreeNode getRootNode() {
        return rootNode;
    }
    
    private TreeNodeControl getRoot() {
        return root;
    }
    
    public int getNodeCount() {
        return nodeCount;
    }
    
    public void addNode(TreeNodeControl node) {
        getChildren().add(node.control());
        ++nodeCount;
    }
    
    @Override
    public void requestLayout() {
        metricsDirty = true;
        super.requestLayout();
    }
    
    private void reset() {
        if (root != null) {
            rootNode.reset();
            getChildren().clear();
            clearSelectedRegion();
            nodeCount = 0;
            addNode(rootNode);
            focusedTreeNode.set(null);
        }
    }

    @Override
    protected void layoutChildren() {
        TreeNodeControl root = getRoot();
        if (root != null) {
            autoSizeNodes(root);
            layoutEdges(root);
        }
    }
    
    private void autoSizeNodes(TreeNodeControl node) {
        if (node.isVisible()) {
            node.autosize();
            Pane r = node.getTypeRectange();
            if (r != null && node.isOpen()) {
                r.autosize();
            }
            for (TreeNodeControl n : node.getChildrenForLayout()) {
                autoSizeNodes(n);
            }
        }
    }
    
    @Override
    protected double computeMinHeight(double width) {
        return computePrefHeight(width);
    }
    
    //the way it works,
    //first min/computePrefHeight/max are called,
    //then set bounds are are set on this
    //then layoutChildren is called (after this has bounds)
    @Override
    protected double computePrefHeight(double width) {
        if (root == null) {
            return super.computePrefHeight(width);
        }
        return setupNodeHeightRecMap().totalHeight;
    }
    
    @Override
    protected double computeMaxHeight(double width) {
        return super.computeMaxHeight(width);
    }
    
    @Override
    protected double computePrefWidth(double height) {
        if (root == null) {
            return super.computePrefWidth(height);
        }
        return setupNodeHeightRecMap().totalWidth;
    }
    
    private NodeRec setupNodeHeightRecMap() {
        if (metricsDirty) {
            rootRec = setupNodes(getRoot(), root == rootNode ? 0 : -ConnEdges.EDGE_LEN, 0);
            metricsDirty = false;
        }
        return rootRec;
    }
    
    private static class NodeRec {
        double childCut;
        double totalHeight;
        double totalWidth;
        NodeRec(double childCut, double totalWidth, double totalHeight) {
            this.childCut = childCut;
            this.totalWidth = totalWidth;
            this.totalHeight = totalHeight;
        }
    }
    private NodeRec rootRec = null;
    
    private NodeRec setupNodes(TreeNodeControl node, double offsetX, double offsetY) {
        node.control().setTranslateX(offsetX);
        if (!node.isOpen()) {
            node.control().setTranslateY(offsetY);
            NodeRec rec = new NodeRec(0, offsetX + node.prefWidth(), node.prefHeight() + VSPACE);
            return rec;
        }
        offsetX += node.prefWidth() + ConnEdges.EDGE_LEN;

        double childHeight = 0;
        TreeNodeControl lastNodeInType = null;
        double chCut = 0;
        Pane r = node.getTypeRectange();
        if (r != null) {
            r.setTranslateY(offsetY);
            r.setTranslateX(offsetX);
            offsetX += TYPE_H_ADD/2;
            int lastChildInType = ((XsdTreeNode.TypeRectangle) r).childrenInType;
            lastNodeInType = node.childNodes.get(lastChildInType);
            childHeight = 40; //space for type text...
            chCut = 20;
        }
        if (!node.hasSingleChild()) {
            offsetX += ConnEdges.EDGE_LEN;
        }

        double prevChildHeight = 0;
        NodeRec firstRec = null;
        NodeRec lastRec = null;
        double maxWidth = offsetX;

        List<TreeNodeControl> childNodes = node.getChildrenForLayout();
        TreeNodeControl lastNode = node.childNodes.get(node.childNodes.size() - 1);
        for (TreeNodeControl n : childNodes) {
            double extra = node.childNodes.indexOf(n) == -1 ? SubstEdges.SUBST_OFFSET : 0.0;
            NodeRec rec = setupNodes(n, offsetX + extra, childHeight + offsetY);
            if (firstRec == null) {
                firstRec = rec;
            }
            if (n == lastNode) {
                prevChildHeight = childHeight;
                lastRec = rec;
            }

            if (rec.totalWidth > maxWidth)
                maxWidth = rec.totalWidth;
            childHeight += rec.totalHeight;
            if (n == lastNodeInType) {
                r.setPrefHeight(childHeight);
                childHeight += 10;

                r.setPrefWidth(Region.USE_COMPUTED_SIZE);
                double prefWidth = r.prefWidth(-1) + 5;
                maxWidth = Double.max(offsetX + prefWidth, maxWidth + TYPE_H_ADD/2);
                r.setPrefWidth(maxWidth - r.getTranslateX());
            }
        }

        //for single child: child cut of this is the same as of child
        chCut += (prevChildHeight + firstRec.childCut + lastRec.childCut)/2;
        node.control().setTranslateY(offsetY + chCut);

        double totalHeight = Double.max(childHeight, chCut + node.prefHeight() + VSPACE);
        NodeRec rec = new NodeRec(chCut, maxWidth, totalHeight);
        return rec;
    }
    
    private void layoutEdges(TreeNodeControl tn) {
        tn.layoutSubstEdges(getElementNodeHeight());
        if (tn.isOpen()) {
            tn.layoutEdges(getElementNodeHeight());
            for (TreeNodeControl n : tn.getChildrenForLayout()) {
                layoutEdges(n);
            }
        }
    }
    

    public Options getOptions() {
        return options;
    }

    public ContextMenu getContextMenu(XsdTreeNode node) {
        contextMenu.getItems().get(1).setDisable(!node.isElement()); //disable copy xpath for non-element
        return contextMenu;
    }

    public XSModel getModel() {
        return model;
    }

    //returns the group definition for a referenced global group's XSModelGroup, or null for an anonymous local compositor
    public XSModelGroupDefinition getModelGroupDefinition(XSModelGroup g) {
        if (modelGroupDefs == null) {
            modelGroupDefs = new IdentityHashMap<>();
            Collection<XSModelGroupDefinition> defs = SchemaUtil.castList(model.getComponents(XSConstants.MODEL_GROUP_DEFINITION).values());
            for (XSModelGroupDefinition mgd : defs) {
                modelGroupDefs.put(mgd.getModelGroup(), mgd);
            }
        }
        return modelGroupDefs.get(g);
    }
    
    private void setSelectedRegion(Region region) {
        if (activeSelectedRegion == region) {
            return;
        }
        clearSelectedRegion();
        activeSelectedRegion = region;
        if (activeSelectedRegion != null && !activeSelectedRegion.getStyleClass().contains("selected-node")) {
            activeSelectedRegion.getStyleClass().add("selected-node");
        }
    }

    private void clearSelectedRegion() {
        if (activeSelectedRegion != null) {
            activeSelectedRegion.getStyleClass().remove("selected-node");
            activeSelectedRegion = null;
        }
    }

    public void onAttributeFocused(XSAttributeUse attr, Region labelRegion) {
        setSelectedRegion(labelRegion);
        focusedTreeNode.set(null);
        if (onNodeFocused != null) {
            onNodeFocused.accept(attr);
        }
    }

    public void onNodeFocused(Object node) {
        if (node instanceof XsdTreeNode xn) {
            setSelectedRegion(xn.getLabel());
        }
        focusedTreeNode.set(node instanceof XsdTreeNode xn ? xn : null);
        if (onNodeFocused != null) {
            onNodeFocused.accept(node);
        }
    }

    public ObjectProperty<XsdTreeNode> focusedTreeNodeProperty() {
        return focusedTreeNode;
    }

    public XsdTreeNode getFocusedTreeNode() {
        return focusedTreeNode.get();
    }

    public void setOnNodeFocusConsumer(Consumer<Object> onFocusedConsumer) {
        this.onNodeFocused = onFocusedConsumer;
    }
   
    /**
     * Runs an action that changes the diagram layout (expand / collapse) and then scrolls the enclosing
     * ScrollPane so that the anchor node stays at the same position on screen.
     */
    public void keepInPlace(Node anchor, Runnable action) {
        ScrollPane sp = findScrollPane();
        if (sp == null || anchor.getScene() == null) {
            action.run();
            return;
        }
        ZoomableScrollPane zsp = sp instanceof ZoomableScrollPane z ? z : null;
        if (zsp != null) {
            zsp.pinContentPosition();
        }
        Bounds before = anchor.localToScene(anchor.getLayoutBounds());
        action.run();
        sp.applyCss(); //once: new nodes need their CSS applied before they can be measured
        //Each pass: layout, measure how far the anchor moved, undo it by scrolling (absorbs what the scroll
        //range allows) and then by top padding (for content that is shorter than the viewport).
        //A second pass is only needed when the correction itself changed the layout (e.g. a scrollbar
        //appeared/disappeared and resized the viewport), so stop as soon as the anchor is back in place.
        for (int pass = 0; pass < MAX_KEEP_PASSES; pass++) {
            sp.layout();
            Bounds now = anchor.localToScene(anchor.getLayoutBounds());
            double dx = now.getMinX() - before.getMinX();
            double dy = now.getMinY() - before.getMinY();
            if (Math.abs(dx) <= KEEP_TOLERANCE && Math.abs(dy) <= KEEP_TOLERANCE) {
                break;
            }
            double restY = scrollBy(sp, dx, dy);
            if (zsp != null && Math.abs(restY) > KEEP_TOLERANCE) {
                zsp.shiftContentVertically(-restY);
            }
        }
    }

    private ScrollPane findScrollPane() {
        for (Node n = getParent(); n != null; n = n.getParent()) {
            if (n instanceof ScrollPane sp) {
                return sp;
            }
        }
        return null;
    }

    //scrolls the content so a node that moved by (dx, dy) on screen is moved back;
    //returns the part of dy that could not be absorbed by scrolling (content not taller than the viewport)
    private static double scrollBy(ScrollPane sp, double dx, double dy) {
        Bounds content = sp.getContent().getLayoutBounds();
        Bounds viewport = sp.getViewportBounds();
        double rangeX = content.getWidth() - viewport.getWidth();
        double rangeY = content.getHeight() - viewport.getHeight();
        if (rangeX > 0 && Math.abs(dx) > KEEP_TOLERANCE) {
            double offset = sp.getHvalue() * rangeX + dx;
            sp.setHvalue(Math.max(sp.getHmin(), Math.min(sp.getHmax(), offset / rangeX)));
        }
        if (rangeY <= 0) {
            return dy;
        }
        double current = sp.getVvalue() * rangeY;
        double target = Math.max(0, Math.min(rangeY, current + dy));
        sp.setVvalue(target / rangeY);
        return dy - (target - current);
    }

    public void onNodeExpanded(TreeNodeControl node) {
        if (onNodeExpanded != null) {
            onNodeExpanded.accept(node);
        }
    }
    
    public void setOnNodeExpandedConsumer(Consumer<TreeNodeControl> onNodeExpanded) {
        this.onNodeExpanded = onNodeExpanded;
    }    
    
}
