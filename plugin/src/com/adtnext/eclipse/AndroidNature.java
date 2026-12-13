package com.adtnext.eclipse;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectNature;

public class AndroidNature implements IProjectNature {
    public static final String ID = "com.adtnext.eclipse.nature";
    private IProject project;

    @Override
    public void configure() {
        // Builder ditambahkan oleh ProjectSetup.
    }

    @Override
    public void deconfigure() {
    }

    @Override
    public IProject getProject() {
        return project;
    }

    @Override
    public void setProject(IProject value) {
        project = value;
    }
}
