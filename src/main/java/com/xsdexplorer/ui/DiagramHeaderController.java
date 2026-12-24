package com.xsdexplorer.ui;

import com.xsdexplorer.XsdTreeNode;
import com.xsdexplorer.XsdTreeView;
import com.xsdexplorer.uihelpers.ZoomableScrollPane;
import javafx.application.Platform;
import javafx.beans.binding.BooleanExpression;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public class DiagramHeaderController {

    public record BreadcrumbItem(XsdTreeNode node, String name, Kind kind) {
        public enum Kind {
            ELEMENT("E"), COMPLEX_TYPE("CT"), GROUP("G"), ANY("ANY");
            public final String badge;
            Kind(String badge) { this.badge = badge; }
        }
    }

    private static final double[] ZOOM_STEPS = {0.25, 0.50, 0.75, 0.90, 1.0, 1.10, 1.25, 1.50, 2.0, 2.50};

    @FXML private Button backBtn;
    @FXML private Button forwardBtn;
    @FXML private ScrollPane breadcrumbScroll;
    @FXML private HBox breadcrumbContainer;
    @FXML private Button validateXmlBtn;
    @FXML private Button sampleXmlBtn;
    @FXML private Button zoomResetBtn;

    private final DoubleProperty zoomFactor = new SimpleDoubleProperty(1.0);

    private XsdTreeView treeView;
    private ZoomableScrollPane scrollPane;
    private Consumer<List<File>> onValidateFilesCallback = files -> {};
    private Runnable onGenerateSampleCallback = () -> {};
    private File initialDir;

    @FXML
    public void initialize() {
        zoomFactor.addListener((obs, oldVal, newVal) ->
                zoomResetBtn.setText(Math.round(newVal.doubleValue() * 100) + "%"));

        breadcrumbScroll.setOnScroll(event -> {
            if (event.getDeltaX() == 0 && event.getDeltaY() != 0 && breadcrumbContainer.getWidth() > 0) {
                double delta = -event.getDeltaY() / breadcrumbContainer.getWidth();
                double clamped = Math.max(0.0, Math.min(1.0, breadcrumbScroll.getHvalue() + delta));
                breadcrumbScroll.setHvalue(clamped);
                event.consume();
            }
        });

        // Restore keyboard Tab traversal on all header toolbar buttons (including zoom controls
        // defined in DiagramHeaderBar.fxml) now that diagram selection persists via .selected-node.
        Parent headerRoot = backBtn != null ? backBtn.getParent() : null;
        while (headerRoot != null && headerRoot.getParent() != null) {
            headerRoot = headerRoot.getParent();
        }
        if (headerRoot != null) {
            enableButtonFocusTraversal(headerRoot);
        }
    }

    private static void enableButtonFocusTraversal(Parent parent) {
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (child instanceof Button btn) {
                btn.setFocusTraversable(true);
            } else if (child instanceof Parent p) {
                enableButtonFocusTraversal(p);
            }
        }
    }

    public void bindWorkspace(XsdTreeView treeView, ZoomableScrollPane scrollPane, BooleanExpression schemaLoaded) {
        this.treeView = treeView;
        this.scrollPane = scrollPane;

        backBtn.disableProperty().bind(treeView.canNavigateBackProperty().not());
        forwardBtn.disableProperty().bind(treeView.canNavigateForwardProperty().not());
        validateXmlBtn.disableProperty().bind(schemaLoaded.not());
        sampleXmlBtn.disableProperty().bind(schemaLoaded.not());

        zoomFactor.bindBidirectional(scrollPane.scaleValueProperty());

        treeView.focusedTreeNodeProperty().addListener((obs, oldNode, newNode) -> {
            if (newNode != null) {
                renderPathForNode(newNode);
            } else if (treeView.getRootNode() != null) {
                renderPathForNode(treeView.getRootNode());
            } else {
                breadcrumbContainer.getChildren().clear();
            }
        });
    }

    public void renderPathForNode(XsdTreeNode activeNode) {
        breadcrumbContainer.getChildren().clear();
        if (activeNode == null) {
            return;
        }

        List<BreadcrumbItem> path = new ArrayList<>();
        XsdTreeNode cur = activeNode;
        while (cur != null) {
            BreadcrumbItem item = toBreadcrumbItem(cur);
            if (item != null) {
                path.add(item);
            }
            cur = cur.getParentTreeNode();
        }
        Collections.reverse(path);

        for (int i = 0; i < path.size(); i++) {
            BreadcrumbItem item = path.get(i);
            boolean isLast = (i == path.size() - 1);

            Button crumbBtn = new Button(item.name());
            crumbBtn.setFocusTraversable(true);
            crumbBtn.getStyleClass().add(isLast ? "crumb-btn-active" : "crumb-btn");

            Label badge = new Label(item.kind().badge);
            badge.getStyleClass().addAll("crumb-badge", "crumb-badge-" + item.kind().badge.toLowerCase());
            crumbBtn.setGraphic(badge);
            crumbBtn.setGraphicTextGap(5);

            crumbBtn.setOnAction(e -> {
                item.node().getLabel().requestFocus();
                if (scrollPane != null) {
                    scrollPane.centerNodeInScrollPane(item.node().getLabel());
                }
            });

            breadcrumbContainer.getChildren().add(crumbBtn);

            if (!isLast) {
                Label chevron = new Label("›");
                chevron.getStyleClass().add("crumb-separator");
                breadcrumbContainer.getChildren().add(chevron);
            }
        }

        Platform.runLater(() -> breadcrumbScroll.setHvalue(1.0));
    }

    private static BreadcrumbItem toBreadcrumbItem(XsdTreeNode node) {
        if (node.isElement()) {
            return new BreadcrumbItem(node, node.getTerm().getName(), BreadcrumbItem.Kind.ELEMENT);
        }
        if (node.isType()) {
            return new BreadcrumbItem(node, node.getTerm().getName(), BreadcrumbItem.Kind.COMPLEX_TYPE);
        }
        if (node.isNamedGroup()) {
            return new BreadcrumbItem(node, node.groupName(), BreadcrumbItem.Kind.GROUP);
        }
        if (node.isAny()) {
            return new BreadcrumbItem(node, "any", BreadcrumbItem.Kind.ANY);
        }
        return null;
    }

    @FXML
    public void onNavigateBack() {
        if (treeView != null) {
            treeView.navigateBack();
        }
    }

    @FXML
    public void onNavigateForward() {
        if (treeView != null) {
            treeView.navigateForward();
        }
    }

    @FXML
    private void onValidateXml() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select XML Files to Validate Against Schema");
        if (initialDir != null && initialDir.exists()) {
            chooser.setInitialDirectory(initialDir.isDirectory() ? initialDir : initialDir.getParentFile());
        }
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("XML Documents (*.xml)", "*.xml"));
        List<File> files = chooser.showOpenMultipleDialog(validateXmlBtn.getScene().getWindow());
        if (files != null && !files.isEmpty()) {
            initialDir = files.get(0).getParentFile();
            onValidateFilesCallback.accept(files);
        }
    }

    @FXML
    private void onGenerateSample() {
        onGenerateSampleCallback.run();
    }

    @FXML
    public void onZoomIn() {
        double current = zoomFactor.get();
        for (double step : ZOOM_STEPS) {
            if (step > current + 0.001) {
                if (scrollPane != null) scrollPane.setScaleValue(step);
                return;
            }
        }
    }

    @FXML
    public void onZoomOut() {
        double current = zoomFactor.get();
        for (int i = ZOOM_STEPS.length - 1; i >= 0; i--) {
            if (ZOOM_STEPS[i] < current - 0.001) {
                if (scrollPane != null) scrollPane.setScaleValue(ZOOM_STEPS[i]);
                return;
            }
        }
    }

    @FXML
    public void onZoomReset() {
        if (scrollPane != null) {
            scrollPane.setScaleValue(1.0);
        }
    }

    @FXML
    public void onZoomFit() {
        if (scrollPane != null) {
            scrollPane.zoomToFit();
        }
    }

    public void setInitialDirectory(File dir) { this.initialDir = dir; }
    public void setOnValidateFiles(Consumer<List<File>> cb) { this.onValidateFilesCallback = cb; }
    public void setOnGenerateSample(Runnable cb) { this.onGenerateSampleCallback = cb; }
}
