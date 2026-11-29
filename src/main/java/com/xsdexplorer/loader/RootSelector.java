package com.xsdexplorer.loader;

import static org.apache.xerces.xs.XSConstants.ELEMENT_DECLARATION;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.apache.xerces.xs.*;

import com.google.common.graph.Graph;
import com.google.common.graph.Graphs;
import com.google.common.graph.MutableGraph;
import com.xsdexplorer.XsdExplorer;
import com.xsdexplorer.LogView.Kind;

public class RootSelector {
	private XSModel model;
    private boolean recursive;
    private String rootMessage;

	public RootSelector(XSModel model) {
		this.model = model;

	}
	
	//select root by element containing maximum number of elements
	public XSElementDeclaration selectRoot() {
	    recursive = false;
	    rootMessage = null;
		XSNamedMap map = model.getComponents(ELEMENT_DECLARATION);
		if (map.isEmpty())
		    return null;

		Candidate best = selectBest(new SchemaGraphBuilder(model).build());
		if (best == null) {
		    //all elements have no children
		    best = new Candidate((XSElementDeclaration) map.item(0), 0);
		}
        SchemaContentGraphBuilder content = new SchemaContentGraphBuilder(model);
        content.build();
        recursive = content.isRecursive(best.element);
        rootMessage = "root detected: "+best.element.getName()+" (contains "+best.elementCount+" child elements, is recursive: "+recursive+")";
        XsdExplorer.addLogViewMessage(Kind.INFO, rootMessage);
        return best.element;
	}

	/** Whether the selected root (or any content reachable from it) is recursive. Valid after selectRoot(). */
	public boolean isRecursive() {
	    return recursive;
	}

	/** Message logged for the selected root, null if none. Valid after selectRoot(). */
	public String getRootMessage() {
	    return rootMessage;
	}

	private record Candidate(XSElementDeclaration element, int elementCount) {}

	//returns top level global element containing maximum number of elements, null if no element has children
	private Candidate selectBest(SchemaGraphBuilder builder) {
	    MutableGraph<XSObject> graph = builder.graph();
        removeSingleNodes(graph);
        System.out.println("Graph with "+graph.nodes().size()+" nodes, "+graph.edges().size()+" edges");
        
        ArrayList<XSObject> topLevel = new ArrayList<>();
        
        MutableGraph<XSObject> origGraph = Graphs.copyOf(graph);
        
        //works faster with transpose graph then transitiveClosuer 
        Graph<XSObject> transpose = Graphs.transpose(graph); //note it is "live" copy, deleting nodes affect it as well
        for (XSElementDeclaration node : builder.globals()) {
            if (!graph.nodes().contains(node)) 
                continue;

            boolean isTopLevel = graph.inDegree(node) == 0;
            Set<XSObject> successors = Graphs.reachableNodes(graph, node);
            if (!isTopLevel) { // check for loops
                List<XSObject> predecessors = Graphs.reachableNodes(transpose, node).stream().filter(n -> n instanceof XSElementDeclaration).toList();
                if (successors.containsAll(predecessors)) {
                    isTopLevel = true; //loop on top level (all predecessors have same node count). We take only this one and remove others
                }
            }
            if (isTopLevel) {
                topLevel.add(node);
            }
            for (XSObject p : successors) { // includes node
                graph.removeNode(p);
            }
        }
  
        System.out.println("Topl level nodes: "+topLevel);
        Candidate best = null;
        for (XSElementDeclaration global : builder.globals()) {
            int sum;
            if (topLevel.contains(global)) {
                Set<XSObject> reachableNodes = Graphs.reachableNodes(origGraph, global);
                sum = reachableNodes.stream().mapToInt(builder::elementCount).sum();
            }
            else if (!origGraph.nodes().contains(global)) {//ignore el that contained by others
                sum = builder.elementCount(global);
            }
            else {
                continue;
            }
            if (sum > (best == null ? 0 : best.elementCount)) {
                best = new Candidate(global, sum);
            }
        }
        return best;
	}

	private static void removeSingleNodes(MutableGraph<XSObject> graph) {
	    graph.nodes().removeIf(n -> graph.degree(n) == 0);
    }
}
