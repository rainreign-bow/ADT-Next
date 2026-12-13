package com.adtnext.engine;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * Penggabung manifest sederhana (bukan manifest-merger resmi): elemen dicocokkan lewat tag +
 * android:name, nilai milik aplikasi menang, placeholder ${applicationId} diganti.
 */
public class ManifestMerger {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    public static void merge(File app, List<File> libraries, String pkg, int minSdk, int targetSdk,
            File out) {
        Document doc = Module.parse(app);
        Element root = doc.getDocumentElement();
        root.setAttribute("package", pkg);
        root.setAttribute("xmlns:android", ANDROID);
        absoluteNames(root, pkg);
        for (File file : libraries) {
            Element other = Module.parse(file).getDocumentElement();
            absoluteNames(other, other.getAttribute("package"));
            for (Element child : children(other)) {
                if (!child.getTagName().equals("uses-sdk")) {
                    add(doc, root, child);
                }
            }
        }
        List<Element> old = new ArrayList<>();
        for (Element e : children(root)) {
            if (e.getTagName().equals("uses-sdk")) {
                old.add(e);
            }
        }
        old.forEach(root::removeChild);
        Element sdk = doc.createElement("uses-sdk");
        sdk.setAttribute("android:minSdkVersion", String.valueOf(minSdk));
        sdk.setAttribute("android:targetSdkVersion", String.valueOf(targetSdk));
        root.insertBefore(sdk, root.getFirstChild());
        finish(root, pkg);
        try {
            out.getParentFile().mkdirs();
            TransformerFactory.newInstance().newTransformer()
                    .transform(new DOMSource(doc), new StreamResult(out));
        } catch (Exception e) {
            throw new Fail("Gagal menulis manifest gabungan: " + e.getMessage());
        }
    }

    private static List<Element> children(Element parent) {
        List<Element> list = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e) {
                list.add(e);
            }
        }
        return list;
    }

    private static void add(Document doc, Element parent, Element child) {
        String name = child.getAttribute("android:name");
        for (Element mine : children(parent)) {
            boolean single = child.getTagName().equals("application") || child.getTagName().equals("queries");
            if (mine.getTagName().equals(child.getTagName())
                    && (single || !name.isEmpty() && mine.getAttribute("android:name").equals(name))) {
                NamedNodeMap attrs = child.getAttributes();
                for (int i = 0; i < attrs.getLength(); i++) {
                    Node a = attrs.item(i);
                    if (!mine.hasAttribute(a.getNodeName()) && !a.getNodeName().startsWith("tools:")) {
                        mine.setAttribute(a.getNodeName(), a.getNodeValue());
                    }
                }
                if (!"remove".equals(mine.getAttribute("tools:node"))) {
                    for (Element grandChild : children(child)) {
                        add(doc, mine, grandChild);
                    }
                }
                return;
            }
        }
        parent.appendChild(doc.importNode(child, true));
    }

    /** ".Main" dan "Main" menjadi nama kelas lengkap. */
    private static void absoluteNames(Element root, String pkg) {
        for (Element app : children(root)) {
            if (!app.getTagName().equals("application")) {
                continue;
            }
            expand(app, "android:name", pkg);
            for (Element e : children(app)) {
                if (e.getTagName().matches("activity|activity-alias|service|receiver|provider")) {
                    expand(e, "android:name", pkg);
                    expand(e, "android:targetActivity", pkg);
                }
            }
        }
    }

    private static void expand(Element e, String attribute, String pkg) {
        String v = e.getAttribute(attribute);
        if (v.isEmpty() || v.startsWith("${")) {
            return;
        }
        if (v.startsWith(".")) {
            e.setAttribute(attribute, pkg + v);
        } else if (!v.contains(".")) {
            e.setAttribute(attribute, pkg + "." + v);
        }
    }

    /** Ganti placeholder, buang tools:*, dan isi android:exported yang wajib sejak Android 12. */
    private static void finish(Element e, String pkg) {
        NamedNodeMap attrs = e.getAttributes();
        for (int i = attrs.getLength() - 1; i >= 0; i--) {
            Node a = attrs.item(i);
            if (a.getNodeName().startsWith("tools:")) {
                e.removeAttribute(a.getNodeName());
            } else {
                a.setNodeValue(a.getNodeValue().replace("${applicationId}", pkg));
            }
        }
        if (e.getTagName().matches("activity|activity-alias|service|receiver")
                && !e.hasAttribute("android:exported")
                && children(e).stream().anyMatch(c -> c.getTagName().equals("intent-filter"))) {
            e.setAttribute("android:exported", "true");
        }
        for (Element child : children(e)) {
            if ("remove".equals(child.getAttribute("tools:node"))) {
                e.removeChild(child);
            } else {
                finish(child, pkg);
            }
        }
    }

    /** Nama kelas activity launcher, atau null. */
    public static String launcher(File manifest) {
        Element root = Module.parse(manifest).getDocumentElement();
        for (Element app : children(root)) {
            for (Element activity : children(app)) {
                for (Element filter : children(activity)) {
                    for (Element c : children(filter)) {
                        if (c.getAttribute("android:name").equals("android.intent.category.LAUNCHER")) {
                            return activity.getAttribute("android:name");
                        }
                    }
                }
            }
        }
        return null;
    }
}
