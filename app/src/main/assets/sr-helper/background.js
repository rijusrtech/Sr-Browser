"use strict";
// The page address is taken from the sender, never from the message body.
browser.runtime.onMessage.addListener(async (message, sender) => {
  if (!sender.tab || sender.frameId !== 0) return;
  if (message.type === "icon") {
    await browser.runtime.sendNativeMessage("browser", { type: "icon", url: sender.url, icon: String(message.icon) });
    return;
  }
  if (message.type !== "page") return;
  const reply = await browser.runtime.sendNativeMessage("browser", { type: "match", url: sender.url });
  for (const item of reply.items) {
    const details = { code: item.code, runAt: item.runAt, frameId: 0 };
    try {
      if (item.kind === "css") await browser.tabs.insertCSS(sender.tab.id, details);
      else await browser.tabs.executeScript(sender.tab.id, details);
    } catch (e) {
      console.error("SR Browser could not run", item.name, e.message);
    }
  }
});
