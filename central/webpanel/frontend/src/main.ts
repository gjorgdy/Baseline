import { mount } from "svelte";
import App from "./App.svelte";

const appRoot = document.querySelector("#app");
if (!appRoot) throw new Error("Admin panel mount point is missing");
mount(App, { target: appRoot });