package com.xsdexplorer.loader;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.apache.xerces.xs.*;

import com.google.common.graph.Graphs;
import com.google.common.graph.Traverser;

/**
 * Graph of effective content, used for recursion detection. Differs from the root selection graph:
 * <ul>
 * <li>self loops are kept: element/type that (also through anonymous types) contains itself is recursive.</li>
 * <li>restriction does not inherit content of the base type, only its own particle counts
 *     (restriction can remove a recursive branch of the base or narrow it).</li>
 * </ul>
 */
class SchemaContentGraphBuilder extends SchemaGraphBuilder {

    SchemaContentGraphBuilder(XSModel model) {
        super(model);
    }

    @Override
    protected boolean allowsSelfLoops() {
        return true;
    }

    @Override
    protected void processRestriction(XSObject parent, XSTypeDefinition baseType, XSParticle particle) {
        if (particle != null)
            processTerm(parent, particle.getTerm());
    }

    /** Whether content reachable from the root (or its substitution group members) contains a cycle. Valid after build(). */
    boolean isRecursive(XSElementDeclaration root) {
        List<XSObject> start = new ArrayList<>();
        if (graph().nodes().contains(root))
            start.add(root);
        for (XSElementDeclaration subst : getSubstitutionGroup(root)) {
            if (graph().nodes().contains(subst))
                start.add(subst);
        }
        if (start.isEmpty())
            return false;
        Set<XSObject> reachable = new LinkedHashSet<>();
        Traverser.forGraph(graph()).breadthFirst(start).forEach(reachable::add);
        return Graphs.hasCycle(Graphs.inducedSubgraph(graph(), reachable));
    }
}
