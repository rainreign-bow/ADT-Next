package com.adtnext.eclipse;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Preview PERKIRAAN layout XML: digambar ulang dengan SWT, bukan oleh Android.
 * Ukuran dalam dp; layar acuan 360 x 720 dp.
 */
public class PreviewRenderer {
    public static final int WIDTH = 360;
    public static final int HEIGHT = 720;

    /** Kotak hasil layout. */
    private static final class Box {
        Element e;
        String tag;
        List<Box> children = new ArrayList<>();
        int x, y, w, h;
    }

    private final File res;
    private final Map<String, String> values = new HashMap<>();
    private GC gc;
    private double scale = 1;
    private int depth;

    public PreviewRenderer(File res) {
        this.res = res;
        File[] files = new File(res, "values").listFiles((d, n) -> n.endsWith(".xml"));
        if (files == null) {
            return;
        }
        for (File f : files) {
            try {
                for (Element e : children(parse(f).getDocumentElement())) {
                    String type = e.getTagName();
                    if (type.matches("string|color|dimen|integer")) {
                        values.put(type + "/" + e.getAttribute("name"), e.getTextContent().trim());
                    }
                }
            } catch (Exception ignored) {
                // File values yang sedang rusak dilewati.
            }
        }
    }

    public static Document parse(File file) throws Exception {
        return factory().newDocumentBuilder().parse(file);
    }

    public static Document parse(String xml) throws Exception {
        return factory().newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new java.io.StringReader(xml)));
    }

    private static DocumentBuilderFactory factory() throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return f;
    }

    public void draw(GC target, Document layout, int left, int top, double zoom) {
        gc = target;
        scale = zoom;
        depth = 0;
        gc.setAntialias(SWT.ON);
        gc.setTextAntialias(SWT.ON);
        Box root = build(layout.getDocumentElement());
        fill(left, top, px(WIDTH), px(HEIGHT), 0xFAFAFA, 0);
        gc.setClipping(left, top, px(WIDTH), px(HEIGHT));
        root.w = size(root, "layout_width", WIDTH, natural(root, WIDTH).x);
        root.h = size(root, "layout_height", HEIGHT, natural(root, WIDTH).y);
        arrange(root);
        paint(root, left, top);
        gc.setClipping((Rectangle) null);
    }

    private static List<Element> children(Element e) {
        List<Element> list = new ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element child) {
                list.add(child);
            }
        }
        return list;
    }

    private Box build(Element e) {
        Box box = new Box();
        box.e = e;
        box.tag = e.getTagName().substring(e.getTagName().lastIndexOf('.') + 1);
        if (box.tag.equals("include") && depth++ < 8) {
            String name = e.getAttribute("layout").replace("@layout/", "");
            try {
                Box inner = build(parse(new File(res, "layout/" + name + ".xml")).getDocumentElement());
                return inner;
            } catch (Exception ignored) {
                return box;
            }
        }
        for (Element child : children(e)) {
            if (!child.getTagName().equals("requestFocus") && !attr(child, "visibility").equals("gone")) {
                box.children.add(build(child));
            }
        }
        return box;
    }

    // ---- nilai -------------------------------------------------------------

    private static String attr(Element e, String name) {
        String v = e.getAttribute("android:" + name);
        if (v.isEmpty()) {
            v = e.getAttribute("app:" + name);
        }
        if (v.isEmpty()) {
            v = e.getAttribute("tools:" + name);
        }
        return v;
    }

    private String resolve(String v) {
        for (int i = 0; i < 5 && v.startsWith("@") && !v.startsWith("@+"); i++) {
            String next = values.get(v.substring(1));
            if (next == null) {
                break;
            }
            v = next;
        }
        return v;
    }

    private int dp(String v, int fallback) {
        String t = resolve(v).replaceAll("(dp|dip|sp|px)$", "");
        try {
            return (int) Math.round(Double.parseDouble(t));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private int color(String v, int fallback) {
        String t = resolve(v);
        if (t.startsWith("#")) {
            String hex = t.substring(1);
            if (hex.length() == 3 || hex.length() == 4) {
                hex = hex.replaceAll("(.)", "$1$1");
            }
            try {
                return (int) (Long.parseLong(hex, 16) & 0xFFFFFF);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        if (t.endsWith("color/white")) {
            return 0xFFFFFF;
        }
        return t.endsWith("color/black") ? 0 : fallback;
    }

    /** edge: Left, Top, Right, Bottom. */
    private int spacing(Element e, String prefix, String edge) {
        String relative = edge.equals("Left") ? "Start" : edge.equals("Right") ? "End" : edge;
        String axis = edge.equals("Left") || edge.equals("Right") ? "Horizontal" : "Vertical";
        for (String name : new String[] { prefix + edge, prefix + relative, prefix + axis, prefix }) {
            String v = attr(e, name);
            if (!v.isEmpty()) {
                return dp(v, 0);
            }
        }
        return 0;
    }

    private int margin(Box b, String edge) {
        return spacing(b.e, "layout_margin", edge);
    }

    private int padding(Box b, String edge) {
        return spacing(b.e, "padding", edge);
    }

    private int size(Box b, String name, int parent, int wrap) {
        String v = attr(b.e, name);
        if (v.equals("match_parent") || v.equals("fill_parent")) {
            return Math.max(0, parent);
        }
        if (v.equals("wrap_content") || v.isEmpty()) {
            return Math.min(wrap, Math.max(0, parent));
        }
        return dp(v, wrap);
    }

    // ---- ukuran ------------------------------------------------------------

    private String text(Box b) {
        String t = resolve(attr(b.e, "text"));
        if (t.isEmpty() && b.tag.endsWith("EditText")) {
            t = resolve(attr(b.e, "hint"));
        }
        return t.replace("\\n", "\n").replace("\\'", "'");
    }

    private Font font(Box b) {
        int sp = dp(attr(b.e, "textSize"), 14);
        FontData data = gc.getDevice().getSystemFont().getFontData()[0];
        int style = attr(b.e, "textStyle").contains("bold") ? SWT.BOLD : SWT.NORMAL;
        // Tinggi font SWT dalam point, dengan 96 dpi: point = piksel x 0.75.
        return new Font(gc.getDevice(), data.getName(), Math.max(1, (int) Math.round(sp * scale * 0.75)), style);
    }

    private Point textSize(Box b) {
        Font f = font(b);
        gc.setFont(f);
        Point p = gc.textExtent(text(b).isEmpty() ? " " : text(b), SWT.DRAW_DELIMITER);
        f.dispose();
        return new Point((int) Math.ceil(p.x / scale), (int) Math.ceil(p.y / scale));
    }

    private static boolean isText(Box b) {
        return b.tag.matches(".*(TextView|EditText|Button|CheckBox|Switch|SwitchCompat)")
                && !b.tag.endsWith("ImageButton");
    }

    private static boolean isList(Box b) {
        return b.tag.matches("ListView|GridView|RecyclerView");
    }

    /** Ukuran wrap_content. */
    private Point natural(Box b, int available) {
        int w = 0;
        int h = 0;
        if (isText(b)) {
            Point t = textSize(b);
            w = t.x;
            h = t.y;
            if (b.tag.endsWith("Button") && !b.tag.equals("RadioButton")) {
                w = Math.max(88, w + 32);
                h = Math.max(48, h + 20);
            } else if (b.tag.endsWith("EditText")) {
                w = Math.max(160, w);
                h = Math.max(48, h + 20);
            } else if (b.tag.matches("CheckBox|RadioButton|Switch|SwitchCompat")) {
                w += 48;
                h = Math.max(32, h);
            }
        } else if (b.tag.matches("ImageView|ImageButton|ProgressBar|FloatingActionButton")) {
            w = h = b.tag.equals("ImageView") ? 48 : 56;
        } else if (isList(b)) {
            w = available;
            h = 240;
        } else {
            boolean linear = b.tag.endsWith("LinearLayout") || b.tag.equals("RadioGroup");
            boolean vertical = attr(b.e, "orientation").equals("vertical");
            for (Box c : b.children) {
                Point n = natural(c, available);
                int cw = fixed(c, "layout_width", n.x) + margin(c, "Left") + margin(c, "Right");
                int ch = fixed(c, "layout_height", n.y) + margin(c, "Top") + margin(c, "Bottom");
                w = linear && !vertical ? w + cw : Math.max(w, cw);
                h = linear && vertical ? h + ch : Math.max(h, ch);
            }
        }
        w += padding(b, "Left") + padding(b, "Right");
        h += padding(b, "Top") + padding(b, "Bottom");
        return new Point(Math.max(w, dp(attr(b.e, "minWidth"), 0)), Math.max(h, dp(attr(b.e, "minHeight"), 0)));
    }

    private int fixed(Box b, String name, int wrap) {
        return dp(attr(b.e, name), wrap);
    }

    // ---- susunan -----------------------------------------------------------

    private void arrange(Box parent) {
        int left = padding(parent, "Left");
        int top = padding(parent, "Top");
        int width = Math.max(0, parent.w - left - padding(parent, "Right"));
        int height = Math.max(0, parent.h - top - padding(parent, "Bottom"));
        if (parent.tag.endsWith("LinearLayout") || parent.tag.equals("RadioGroup")) {
            linear(parent, left, top, width, height);
        } else {
            boolean scroll = parent.tag.endsWith("ScrollView");
            for (Box c : parent.children) {
                Point n = natural(c, width);
                c.w = size(c, "layout_width", width - margin(c, "Left") - margin(c, "Right"), n.x);
                c.h = size(c, "layout_height", (scroll ? 10000 : height) - margin(c, "Top") - margin(c, "Bottom"), n.y);
                if (scroll && attr(c.e, "layout_height").matches("match_parent|fill_parent")) {
                    c.h = n.y;
                }
            }
            if (parent.tag.equals("RelativeLayout") || parent.tag.equals("ConstraintLayout")) {
                relative(parent, left, top, width, height);
            } else {
                for (Box c : parent.children) {
                    String g = attr(c.e, "layout_gravity");
                    c.x = place(g, true, left, width, c.w, margin(c, "Left"), margin(c, "Right"));
                    c.y = place(g, false, top, height, c.h, margin(c, "Top"), margin(c, "Bottom"));
                }
            }
        }
        parent.children.forEach(this::arrange);
    }

    private static int place(String gravity, boolean horizontal, int start, int room, int size,
            int before, int after) {
        boolean center = gravity.contains(horizontal ? "center_horizontal" : "center_vertical")
                || gravity.matches("(.*\\|)?center(\\|.*)?");
        boolean end = horizontal ? gravity.contains("end") || gravity.contains("right") : gravity.contains("bottom");
        if (center) {
            return start + (room - size + before - after) / 2;
        }
        return end ? start + room - size - after : start + before;
    }

    private void linear(Box parent, int left, int top, int width, int height) {
        boolean vertical = attr(parent.e, "orientation").equals("vertical");
        int used = 0;
        double weights = 0;
        for (Box c : parent.children) {
            double weight = number(attr(c.e, "layout_weight"));
            weights += weight;
            Point n = natural(c, width);
            c.w = size(c, "layout_width", width - margin(c, "Left") - margin(c, "Right"), n.x);
            c.h = size(c, "layout_height", height - margin(c, "Top") - margin(c, "Bottom"), n.y);
            if (weight > 0) {
                if (vertical && fixed(c, "layout_height", -1) == 0) {
                    c.h = 0;
                } else if (!vertical && fixed(c, "layout_width", -1) == 0) {
                    c.w = 0;
                }
            }
            used += vertical ? c.h + margin(c, "Top") + margin(c, "Bottom")
                    : c.w + margin(c, "Left") + margin(c, "Right");
        }
        int spare = (vertical ? height : width) - used;
        if (weights > 0) {
            for (Box c : parent.children) {
                int extra = (int) (spare * number(attr(c.e, "layout_weight")) / weights);
                if (vertical) {
                    c.h = Math.max(0, c.h + extra);
                } else {
                    c.w = Math.max(0, c.w + extra);
                }
            }
            spare = 0;
        }
        String gravity = attr(parent.e, "gravity");
        int at = vertical ? place(gravity, false, top, height, height - spare, 0, 0)
                : place(gravity, true, left, width, width - spare, 0, 0);
        for (Box c : parent.children) {
            String g = attr(c.e, "layout_gravity").isEmpty() ? gravity : attr(c.e, "layout_gravity");
            if (vertical) {
                c.x = place(g, true, left, width, c.w, margin(c, "Left"), margin(c, "Right"));
                c.y = at + margin(c, "Top");
                at = c.y + c.h + margin(c, "Bottom");
            } else {
                c.y = place(g, false, top, height, c.h, margin(c, "Top"), margin(c, "Bottom"));
                c.x = at + margin(c, "Left");
                at = c.x + c.w + margin(c, "Right");
            }
        }
    }

    private static double number(String s) {
        try {
            return s.isEmpty() ? 0 : Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String id(String reference) {
        return reference.substring(reference.indexOf('/') + 1);
    }

    /** RelativeLayout dan sebagian ConstraintLayout. */
    private void relative(Box parent, int left, int top, int width, int height) {
        Map<String, Box> ids = new HashMap<>();
        parent.children.forEach(c -> ids.put(id(attr(c.e, "id")), c));
        for (Box c : parent.children) {
            c.x = left + margin(c, "Left");
            c.y = top + margin(c, "Top");
        }
        // Diulang supaya rujukan ke view yang ditulis belakangan ikut tersusun.
        for (int pass = 0; pass < 3; pass++) {
            for (Box c : parent.children) {
                axis(c, ids, true, left, width);
                axis(c, ids, false, top, height);
            }
        }
    }

    private void axis(Box c, Map<String, Box> ids, boolean horizontal, int start, int room) {
        String a = horizontal ? "Start" : "Top";
        String z = horizontal ? "End" : "Bottom";
        String a2 = horizontal ? "Left" : "Top";
        String z2 = horizontal ? "Right" : "Bottom";
        int before = margin(c, a2);
        int after = margin(c, z2);
        Integer from = null;
        Integer to = null;
        // ConstraintLayout
        for (String side : new String[] { a, a2 }) {
            if (!attr(c.e, "layout_constraint" + side + "_to" + a + "Of").isEmpty()) {
                Box t = ids.get(id(attr(c.e, "layout_constraint" + side + "_to" + a + "Of")));
                from = (t == null ? start : position(t, horizontal)) + before;
            } else if (!attr(c.e, "layout_constraint" + side + "_to" + z + "Of").isEmpty()) {
                Box t = ids.get(id(attr(c.e, "layout_constraint" + side + "_to" + z + "Of")));
                from = (t == null ? start + room : position(t, horizontal) + length(t, horizontal)) + before;
            }
        }
        for (String side : new String[] { z, z2 }) {
            if (!attr(c.e, "layout_constraint" + side + "_to" + z + "Of").isEmpty()) {
                Box t = ids.get(id(attr(c.e, "layout_constraint" + side + "_to" + z + "Of")));
                to = (t == null ? start + room : position(t, horizontal) + length(t, horizontal)) - after;
            } else if (!attr(c.e, "layout_constraint" + side + "_to" + a + "Of").isEmpty()) {
                Box t = ids.get(id(attr(c.e, "layout_constraint" + side + "_to" + a + "Of")));
                to = (t == null ? start : position(t, horizontal)) - after;
            }
        }
        // RelativeLayout
        if (attr(c.e, "layout_alignParent" + a).equals("true") || attr(c.e, "layout_alignParent" + a2).equals("true")) {
            from = start + before;
        }
        if (attr(c.e, "layout_alignParent" + z).equals("true") || attr(c.e, "layout_alignParent" + z2).equals("true")) {
            to = start + room - after;
        }
        String[] afterRefs = horizontal ? new String[] { "layout_toEndOf", "layout_toRightOf" }
                : new String[] { "layout_below" };
        String[] beforeRefs = horizontal ? new String[] { "layout_toStartOf", "layout_toLeftOf" }
                : new String[] { "layout_above" };
        for (String name : afterRefs) {
            Box t = ids.get(id(attr(c.e, name)));
            if (!attr(c.e, name).isEmpty() && t != null) {
                from = position(t, horizontal) + length(t, horizontal) + margin(t, z2) + before;
            }
        }
        for (String name : beforeRefs) {
            Box t = ids.get(id(attr(c.e, name)));
            if (!attr(c.e, name).isEmpty() && t != null) {
                to = position(t, horizontal) - margin(t, a2) - after;
            }
        }
        boolean center = attr(c.e, "layout_centerInParent").equals("true")
                || attr(c.e, horizontal ? "layout_centerHorizontal" : "layout_centerVertical").equals("true");
        int value = position(c, horizontal);
        int size = length(c, horizontal);
        if (from != null && to != null) {
            if (fixed(c, horizontal ? "layout_width" : "layout_height", -1) == 0) {
                size = Math.max(0, to - from);
                value = from;
            } else {
                value = from + (to - from - size) / 2;
            }
        } else if (from != null) {
            value = from;
        } else if (to != null) {
            value = to - size;
        } else if (center) {
            value = start + (room - size) / 2;
        }
        if (horizontal) {
            c.x = value;
            c.w = size;
        } else {
            c.y = value;
            c.h = size;
        }
    }

    private static int position(Box b, boolean horizontal) {
        return horizontal ? b.x : b.y;
    }

    private static int length(Box b, boolean horizontal) {
        return horizontal ? b.w : b.h;
    }

    // ---- gambar ------------------------------------------------------------

    private int px(double dp) {
        return (int) Math.round(dp * scale);
    }

    private void fill(int x, int y, int w, int h, int rgb, int radius) {
        Color c = new Color(gc.getDevice(), rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255);
        gc.setBackground(c);
        if (radius > 0) {
            gc.fillRoundRectangle(x, y, w, h, radius * 2, radius * 2);
        } else {
            gc.fillRectangle(x, y, w, h);
        }
        c.dispose();
    }

    private void ink(int rgb) {
        Color c = new Color(gc.getDevice(), rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255);
        gc.setForeground(c);
        c.dispose();
    }

    private void background(Box b, int x, int y) {
        String v = attr(b.e, "background");
        int rgb = -1;
        int radius = 0;
        if (v.startsWith("@drawable/")) {
            try {
                Document d = parse(new File(res, "drawable/" + v.substring(10) + ".xml"));
                org.w3c.dom.NodeList solid = d.getElementsByTagName("solid");
                if (solid.getLength() > 0) {
                    rgb = color(attr((Element) solid.item(0), "color"), 0xDDDDDD);
                }
                org.w3c.dom.NodeList corners = d.getElementsByTagName("corners");
                if (corners.getLength() > 0) {
                    radius = dp(attr((Element) corners.item(0), "radius"), 0);
                }
                org.w3c.dom.NodeList shape = d.getElementsByTagName("shape");
                if (shape.getLength() > 0 && attr((Element) shape.item(0), "shape").equals("oval")) {
                    radius = Math.min(b.w, b.h) / 2;
                }
            } catch (Exception ignored) {
                // Drawable gambar atau tidak ada: tidak digambar.
            }
        } else if (!v.isEmpty()) {
            rgb = color(v, -1);
        }
        if (rgb >= 0) {
            fill(x, y, px(b.w), px(b.h), rgb, px(radius));
        }
    }

    private void paint(Box b, int originX, int originY) {
        int x = originX + px(b.x);
        int y = originY + px(b.y);
        int w = px(b.w);
        int h = px(b.h);
        boolean button = b.tag.endsWith("Button") && !b.tag.matches("ImageButton|RadioButton|FloatingActionButton");
        if (button && attr(b.e, "background").isEmpty()) {
            fill(x, y + px(4), w, h - px(8), 0xD6D7D7, px(4));
        }
        background(b, x, y);
        if (isText(b)) {
            paintText(b, x, y, w, h, button);
        } else if (b.tag.matches("ImageView|ImageButton|FloatingActionButton") && vector(b, x, y, w, h)) {
            // Sudah digambar.
        } else if (b.tag.matches("ImageView|ImageButton|FloatingActionButton")) {
            ink(0x9E9E9E);
            int s = Math.min(px(24), Math.min(w, h));
            gc.drawRectangle(x + (w - s) / 2, y + (h - s) / 2, s, s);
            gc.drawLine(x + (w - s) / 2, y + (h + s) / 2, x + (w + s) / 2, y + (h - s) / 2);
        } else if (b.tag.equals("ProgressBar")) {
            ink(0x6750A4);
            gc.setLineWidth(px(4));
            gc.drawArc(x + px(12), y + px(12), w - px(24), h - px(24), 0, 270);
            gc.setLineWidth(1);
        } else if (isList(b)) {
            for (int i = 0; i < 4 && (i + 1) * 56 <= b.h; i++) {
                fill(x + px(16), y + px(i * 56 + 14), px(Math.max(0, b.w - 140)), px(10), 0xD0D0D0, px(4));
                fill(x + px(16), y + px(i * 56 + 32), px(Math.max(0, b.w - 60)), px(8), 0xE4E4E4, px(4));
            }
        } else if (b.children.isEmpty() && !b.tag.equals("View") && !b.tag.endsWith("Layout")) {
            ink(0x9E9E9E);
            gc.drawRectangle(x, y, Math.max(0, w - 1), Math.max(0, h - 1));
            gc.drawText(b.tag, x + 4, y + 2, true);
        }
        for (Box c : b.children) {
            paint(c, x, y);
        }
    }

    /** Vector drawable: perintah M L H V C S Q Z; lainnya digambar sebagai garis ke titik akhirnya. */
    private boolean vector(Box b, int x, int y, int w, int h) {
        String src = attr(b.e, "src");
        if (!src.startsWith("@drawable/")) {
            return false;
        }
        try {
            Element root = parse(new File(res, "drawable/" + src.substring(10) + ".xml")).getDocumentElement();
            if (!root.getTagName().equals("vector")) {
                return false;
            }
            double viewW = Double.parseDouble(attr(root, "viewportWidth"));
            double viewH = Double.parseDouble(attr(root, "viewportHeight"));
            int size = Math.min(px(dp(attr(root, "width"), 24)), Math.min(w, h));
            org.w3c.dom.NodeList paths = root.getElementsByTagName("path");
            for (int i = 0; i < paths.getLength(); i++) {
                Element p = (Element) paths.item(i);
                int rgb = color(attr(b.e, "tint"), color(attr(p, "fillColor"), 0x616161));
                org.eclipse.swt.graphics.Path path = new org.eclipse.swt.graphics.Path(gc.getDevice());
                trace(path, attr(p, "pathData"), x + (w - size) / 2f, y + (h - size) / 2f,
                        (float) (size / viewW), (float) (size / viewH));
                Color c = new Color(gc.getDevice(), rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255);
                gc.setBackground(c);
                gc.fillPath(path);
                c.dispose();
                path.dispose();
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void trace(org.eclipse.swt.graphics.Path path, String data, float left, float top,
            float sx, float sy) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("[A-Za-z]|-?(\\d+\\.?\\d*|\\.\\d+)([eE]-?\\d+)?").matcher(data);
        List<String> tokens = new ArrayList<>();
        while (m.find()) {
            tokens.add(m.group());
        }
        float cx = 0, cy = 0, startX = 0, startY = 0, lastX = 0, lastY = 0;
        char command = 'M';
        int i = 0;
        while (i < tokens.size()) {
            if (Character.isLetter(tokens.get(i).charAt(0))) {
                command = tokens.get(i++).charAt(0);
            }
            char type = Character.toUpperCase(command);
            if (type == 'Z') {
                path.close();
                cx = startX;
                cy = startY;
                continue;
            }
            int count = type == 'H' || type == 'V' ? 1 : type == 'C' ? 6 : type == 'S' || type == 'Q' ? 4
                    : type == 'A' ? 7 : 2;
            if (i + count > tokens.size()) {
                break;
            }
            float[] n = new float[count];
            for (int k = 0; k < count; k++) {
                n[k] = Float.parseFloat(tokens.get(i++));
            }
            boolean relative = Character.isLowerCase(command);
            float bx = relative ? cx : 0;
            float by = relative ? cy : 0;
            float nx = type == 'V' ? cx : bx + (type == 'A' ? n[5] : type == 'H' ? n[0] : n[count - 2]);
            float ny = type == 'H' ? cy : by + (type == 'A' ? n[6] : type == 'V' ? n[0] : n[count - 1]);
            if (type == 'M') {
                path.moveTo(left + nx * sx, top + ny * sy);
                startX = nx;
                startY = ny;
                command = relative ? 'l' : 'L';
            } else if (type == 'C' || type == 'S') {
                float x1 = type == 'C' ? bx + n[0] : 2 * cx - lastX;
                float y1 = type == 'C' ? by + n[1] : 2 * cy - lastY;
                lastX = bx + n[count - 4];
                lastY = by + n[count - 3];
                path.cubicTo(left + x1 * sx, top + y1 * sy, left + lastX * sx, top + lastY * sy,
                        left + nx * sx, top + ny * sy);
            } else if (type == 'Q') {
                path.quadTo(left + (bx + n[0]) * sx, top + (by + n[1]) * sy, left + nx * sx, top + ny * sy);
            } else {
                path.lineTo(left + nx * sx, top + ny * sy);
            }
            cx = nx;
            cy = ny;
            if (type != 'C' && type != 'S') {
                lastX = cx;
                lastY = cy;
            }
        }
    }

    private void paintText(Box b, int x, int y, int w, int h, boolean button) {
        boolean edit = b.tag.endsWith("EditText");
        boolean hint = edit && attr(b.e, "text").isEmpty();
        if (edit && attr(b.e, "background").isEmpty()) {
            ink(0x8A8A8A);
            gc.drawLine(x + px(4), y + h - px(8), x + w - px(4), y + h - px(8));
        }
        int extra = 0;
        if (b.tag.matches("CheckBox|RadioButton")) {
            ink(0x6750A4);
            int s = px(18);
            if (b.tag.equals("RadioButton")) {
                gc.drawOval(x + px(6), y + (h - s) / 2, s, s);
            } else {
                gc.drawRectangle(x + px(6), y + (h - s) / 2, s, s);
            }
            extra = px(36);
        } else if (b.tag.startsWith("Switch")) {
            fill(x + w - px(44), y + h / 2 - px(8), px(40), px(16), 0xBDBDBD, px(8));
        }
        String gravity = attr(b.e, "gravity");
        if (gravity.isEmpty()) {
            gravity = button ? "center" : edit || extra > 0 ? "center_vertical" : "";
        }
        Point t = textSize(b);
        int tw = px(t.x);
        int th = px(t.y);
        int tx = place(gravity, true, x + px(padding(b, "Left")) + extra,
                w - px(padding(b, "Left") + padding(b, "Right")) - extra, tw, 0, 0);
        int ty = place(gravity, false, y + px(padding(b, "Top")),
                h - px(padding(b, "Top") + padding(b, "Bottom")), th, 0, 0);
        Font f = font(b);
        gc.setFont(f);
        ink(hint ? color(attr(b.e, "textColorHint"), 0x8A8A8A) : color(attr(b.e, "textColor"), 0x212121));
        Rectangle old = gc.getClipping();
        gc.setClipping(old.intersection(new Rectangle(x, y, w, h)));
        gc.drawText(text(b), tx, ty, SWT.DRAW_TRANSPARENT | SWT.DRAW_DELIMITER);
        gc.setClipping(old);
        gc.setFont(null);
        f.dispose();
    }
}
