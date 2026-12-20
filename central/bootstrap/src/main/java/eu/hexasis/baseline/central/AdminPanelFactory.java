package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminPanel;

import java.io.IOException;

@FunctionalInterface
interface AdminPanelFactory {
	AdminPanel create(BaselineServer server) throws IOException;
}