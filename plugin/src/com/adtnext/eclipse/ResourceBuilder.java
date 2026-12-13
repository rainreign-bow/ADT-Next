package com.adtnext.eclipse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Path;

/** Membuat ulang R.java saat res/ atau manifest berubah, dan menandai error aapt2. */
public class ResourceBuilder extends IncrementalProjectBuilder {
    public static final String ID = "com.adtnext.eclipse.builder";
    static final String MARKER = "com.adtnext.eclipse.problem";
    private static final Pattern ERROR = Pattern.compile("(?:\\[exec\\] )?(.+?):(\\d+): (?:\\w+ )?error: (.*)");

    @Override
    protected IProject[] build(int kind, Map<String, String> args, IProgressMonitor monitor)
            throws CoreException {
        IProject project = getProject();
        if (kind != FULL_BUILD && !changed(getDelta(project))) {
            return null;
        }
        project.deleteMarkers(MARKER, true, IResource.DEPTH_INFINITE);
        List<String> lines = new ArrayList<>();
        try {
            Engine.ant(project, "resources", List.of(), lines::add, monitor);
        } catch (CoreException e) {
            boolean located = false;
            for (String line : lines) {
                Matcher m = ERROR.matcher(line.trim());
                if (m.matches()) {
                    IPath path = new Path(m.group(1));
                    IPath root = project.getLocation();
                    IResource file = root.isPrefixOf(path)
                            ? project.findMember(path.makeRelativeTo(root)) : null;
                    mark(file == null ? project : file, m.group(3), Integer.parseInt(m.group(2)));
                    located = true;
                }
            }
            if (!located) {
                mark(project, e.getStatus().getMessage(), 0);
            }
        }
        project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
        AndroidClasspath.refresh(project);
        AndroidClasspath.refreshAll(); // library project ikut mendapat daftar library terbaru
        return null;
    }

    private static void mark(IResource resource, String message, int line) throws CoreException {
        IMarker marker = resource.createMarker(MARKER);
        marker.setAttribute(IMarker.MESSAGE, message);
        marker.setAttribute(IMarker.SEVERITY, IMarker.SEVERITY_ERROR);
        if (line > 0) {
            marker.setAttribute(IMarker.LINE_NUMBER, line);
        }
    }

    private static boolean changed(IResourceDelta delta) {
        return delta == null || delta.findMember(new Path("res")) != null
                || delta.findMember(new Path("AndroidManifest.xml")) != null
                || delta.findMember(new Path("project.properties")) != null
                || delta.findMember(new Path("ivy.xml")) != null
                || delta.findMember(new Path("libs")) != null;
    }

    @Override
    protected void clean(IProgressMonitor monitor) throws CoreException {
        getProject().deleteMarkers(MARKER, true, IResource.DEPTH_INFINITE);
    }
}
