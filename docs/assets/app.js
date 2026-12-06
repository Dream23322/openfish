(() => {
  const toggle = document.querySelector(".nav-toggle");
  const nav = document.getElementById("site-nav");

  if (toggle && nav) {
    toggle.addEventListener("click", () => {
      const open = nav.classList.toggle("open");
      toggle.setAttribute("aria-expanded", String(open));
    });

    nav.addEventListener("click", (event) => {
      if (event.target instanceof HTMLAnchorElement) {
        nav.classList.remove("open");
        toggle.setAttribute("aria-expanded", "false");
      }
    });

    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape" && nav.classList.contains("open")) {
        nav.classList.remove("open");
        toggle.setAttribute("aria-expanded", "false");
        toggle.focus();
      }
    });
  }

  const shell = document.getElementById("landing-shell");
  const arrow = document.querySelector(".contact-arrow");
  const links = document.getElementById("landing-links");

  if (shell && arrow && links) {
    const setOpen = (open) => {
      shell.classList.toggle("links-open", open);
      arrow.setAttribute("aria-expanded", String(open));
      links.setAttribute("aria-hidden", String(!open));
      links.inert = !open;
    };

    arrow.addEventListener("click", () => {
      setOpen(!shell.classList.contains("links-open"));
    });

    document.addEventListener("click", (event) => {
      if (shell.classList.contains("links-open") && !shell.contains(event.target)) {
        setOpen(false);
      }
    });

    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape" && shell.classList.contains("links-open")) {
        const focusWasInside = links.contains(document.activeElement);
        setOpen(false);
        if (focusWasInside) {
          arrow.focus();
        }
      }
    });
  }

  document.querySelectorAll(".table-wrap table").forEach((table) => {
    const headers = [...table.querySelectorAll("thead th")].map((th) => th.textContent.trim());
    table.querySelectorAll("tbody tr").forEach((row) => {
      [...row.children].forEach((cell, index) => {
        if (headers[index]) {
          cell.setAttribute("data-label", headers[index]);
        }
      });
    });
  });

  document.querySelectorAll("pre").forEach((pre) => {
    if (pre.closest(".terminal")) {
      return;
    }

    const wrapper = document.createElement("div");
    wrapper.className = "code-block";
    pre.parentNode.insertBefore(wrapper, pre);
    wrapper.appendChild(pre);

    const button = document.createElement("button");
    button.type = "button";
    button.className = "copy-button";
    button.textContent = "Copy";
    button.setAttribute("aria-label", "Copy this code block");

    button.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(pre.innerText);
        button.textContent = "Copied";
        button.classList.add("copied");
      } catch {
        const range = document.createRange();
        range.selectNodeContents(pre);
        const selection = window.getSelection();
        selection.removeAllRanges();
        selection.addRange(range);
        button.textContent = "Selected";
      }
      window.setTimeout(() => {
        button.textContent = "Copy";
        button.classList.remove("copied");
      }, 1600);
    });

    wrapper.appendChild(button);
  });
})();
