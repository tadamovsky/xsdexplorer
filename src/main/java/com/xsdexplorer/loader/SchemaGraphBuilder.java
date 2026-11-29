package com.xsdexplorer.loader;

import static com.xsdexplorer.SchemaUtil.groupParticles;
import static org.apache.xerces.impl.xs.SchemaGrammar.isAnyType;
import static org.apache.xerces.xs.XSConstants.ELEMENT_DECLARATION;
import static org.apache.xerces.xs.XSConstants.TYPE_DEFINITION;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;

import org.apache.commons.lang3.mutable.MutableInt;
import org.apache.xerces.impl.xs.XSComplexTypeDecl;
import org.apache.xerces.impl.xs.XSElementDecl;
import org.apache.xerces.xs.*;

import com.google.common.graph.GraphBuilder;
import com.google.common.graph.MutableGraph;

/**
 * Builds a dependency graph of a schema: nodes are global elements and complex types,
 * edge A -> B means "content of A contains/derives from B" (via global element ref,
 * named type, base type or substitution group member).
 * Local elements and anonymous types are folded into their owner node,
 * the number of elements folded into each node is available via {@link #elementCount}.
 * <p>
 * This base version is the graph used for root selection: it has no self loops
 * and restriction is treated as dependency on the base type.
 * Subclasses change the graph semantics by overriding the policy hooks
 * {@link #allowsSelfLoops()} and {@link #processRestriction}.
 * <p>
 * Instance is single use: call {@link #build()} once, then read the results.
 */
class SchemaGraphBuilder {
    protected final XSModel model;
    private MutableGraph<XSObject> graph;
    private final IdentityHashMap<XSObject, MutableInt> inlineElementCount = new IdentityHashMap<>();
    //global elements that have child elements, in model order
    private final List<XSElementDecl> globals = new ArrayList<>();

    SchemaGraphBuilder(XSModel model) {
        this.model = model;
    }

    // ---- policy hooks ----

    /** Whether edge from node to itself is kept (recursion) or dropped. */
    protected boolean allowsSelfLoops() {
        return false;
    }

    /**
     * Complex type derived by restriction from base type that has child elements.
     * Default: depend on base type, ignore own (restricted) particle.
     * @param particle own particle of the restriction, may be null
     */
    protected void processRestriction(XSObject parent, XSTypeDefinition baseType, XSParticle particle) {
        putEdge(parent, baseType);
    }

    // ---- results ----

    MutableGraph<XSObject> graph() {
        return graph;
    }

    List<XSElementDecl> globals() {
        return globals;
    }

    int elementCount(XSObject node) {
        MutableInt ret = inlineElementCount.get(node);
        return ret == null ? 0 : ret.getValue();
    }

    // ---- traversal ----

    SchemaGraphBuilder build() {
        graph = GraphBuilder.directed().allowsSelfLoops(allowsSelfLoops()).build();

        XSNamedMap elements = model.getComponents(ELEMENT_DECLARATION);
        for (int i = 0; i < elements.getLength(); ++i) {
            processGlobalElement((XSElementDecl) elements.item(i));
        }

        XSNamedMap types = model.getComponents(TYPE_DEFINITION);
        for (int i = 0; i < types.getLength(); ++i) {
            XSTypeDefinition td = (XSTypeDefinition) types.item(i);
            if (isAnyType(td) || !(td instanceof XSComplexTypeDecl))
                continue;
            processGlobalType((XSComplexTypeDecl) td);
        }
        return this;
    }

    private void processGlobalElement(XSElementDecl el) {
        XSTypeDefinition td = el.getTypeDefinition();
        XSParticle particle = (td instanceof XSComplexTypeDecl t ? t.getParticle() : null);
        if (particle == null)
            return; //not containing other elements
        globals.add(el);
        if (!td.getAnonymous()) {
            putEdge(el, td);
            return;
        }
        processType(el, (XSComplexTypeDecl) td);
    }

    private void processGlobalType(XSComplexTypeDecl td) {
        if (td.getParticle() == null)
            return;
        processType(td, td);
    }

    private void processType(XSObject parent, XSComplexTypeDecl td) {
        XSParticle p = td.getParticle();
        XSTypeDefinition baseType = td.getBaseType();
        XSParticle baseP = (baseType instanceof XSComplexTypeDecl t ? t.getParticle() : null);
        if (!isAnyType(baseType) && baseP != null) {
            if (td.getDerivationMethod() == XSConstants.DERIVATION_RESTRICTION) {
                processRestriction(parent, baseType, p);
                return;
            }
            //extension: content of base is reachable through base type
            putEdge(parent, baseType);
            if (baseP == p)
                return; //only attributes were added
        }
        for (XSParticle pp : groupParticles(p.getTerm())) {
            if (pp != baseP) //skip the part inherited from base type
                processTerm(parent, pp.getTerm());
        }
    }

    protected final void processTerm(XSObject parent, XSTerm term) {
        if (term.getType() == XSConstants.ELEMENT_DECLARATION) {
            XSElementDecl el = (XSElementDecl) term;
            inlineElementCount.computeIfAbsent(parent, p -> new MutableInt()).increment();
            if (el.getScope() == XSConstants.SCOPE_GLOBAL) {
                putEdge(parent, term);
                for (XSElementDeclaration subst : getSubstitutionGroup(el)) {
                    putEdge(parent, subst);
                }
                return;
            }
            XSTypeDefinition td = el.getTypeDefinition();
            XSParticle particle = (td instanceof XSComplexTypeDecl t ? t.getParticle() : null);
            if (particle == null)
                return;
            if (!td.getAnonymous()) {
                putEdge(parent, td);
                return;
            }
            processType(parent, (XSComplexTypeDecl) td);
        }
        else if (term.getType() == XSConstants.MODEL_GROUP) {
            for (XSParticle p : groupParticles(term)) {
                processTerm(parent, p.getTerm());
            }
        }
    }

    protected final void putEdge(XSObject parent, XSObject child) {
        if (parent == child && !allowsSelfLoops())
            return;
        graph.putEdge(parent, child);
    }

    @SuppressWarnings("unchecked")
    protected final List<XSElementDeclaration> getSubstitutionGroup(XSElementDeclaration el) {
        List<XSElementDeclaration> ret = model.getSubstitutionGroup(el);
        return ret == null ? Collections.emptyList() : ret;
    }
}
