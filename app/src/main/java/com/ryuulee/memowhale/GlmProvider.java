package com.ryuulee.memowhale;

import android.app.Activity;
import android.widget.FrameLayout;

/**
 * 智谱清言（chatglm.cn）
 * 探针实测（2026-11-08 11:2x）：游客直接能用，无滑块；
 * 回答区 = .answer-content-wrap .markdown-body；默认会联网搜索，所以偏慢。
 */
public class GlmProvider extends WebAiProvider {

    public GlmProvider(Activity a, FrameLayout host) { super(a, host); }

    @Override public String name() { return Providers.GLM; }
    @Override protected String url() { return "https://chatglm.cn/"; }
    @Override protected String inputJs() { return PICK_INPUT; }

    /**
     * GLM 会自己联网搜索，而且「极致」思考在长 Prompt（审判/改题）下会想 3 分钟以上。
     * 2026-11-09 实测：当审判者时 180 秒不够，会整场中止。放宽到 4 分钟。
     */
    @Override protected long timeoutMs() { return 240000; }
    @Override protected String readSelector() {
        // ⚠️ GLM 的"思考过程"和"正式回答"用的是同一个 .markdown-body，
        // 区别在上一层：思考块的外层是 .answer-content-wrap.text-advan…，还裹在 .thinking-content 里。
        // 不带这个排除的话，抓到的会是它自己的推理独白（实测存进去是"用户的请求看起来有些奇怪…"）。
        return ".answer-content-wrap:not([class*='text-advan']) .markdown-body";
    }

    /** GLM 分段停顿久（边搜边写），4 秒才算说完，否则会截在半句上。 */
    @Override protected long stableMs() { return 4000; }

    /**
     * 每次提问前要做两件事，按顺序：
     *   ① 把思考强度调到「深度」（中间档）——「极致」在长 Prompt 下会想 5 分钟以上，实测整场中止；
     *   ② 点「新对话」——GLM 会恢复上一个会话，不新开就会接着旧话题答。
     *
     * 这两件事都涉及"点开菜单等它渲染"的多步交互，一次 JS 做不完，
     * 所以用 window 上的状态标记配合基类的重试：没做完就返回 'none' 让它再叫一次。
     */
    @Override protected String preAskJs() {
        return "(function(){"
             + "var S=window.__mwGlm||(window.__mwGlm={think:0,chat:0});"
             // ---- ① 思考强度 ----
             + "if(!S.think){"
             + "  var trig=document.querySelector('.think-mode-trigger');"
             + "  if(!trig){return 'none';}"
             + "  var label=(trig.innerText||'').replace(/\\s+/g,'');"
             + "  if(label.indexOf('深度')>=0){S.think=1;}"
             + "  else{"
             + "    var list=document.querySelector('.think-mode-list');"
             + "    if(!list||list.offsetHeight===0){trig.click();return 'think-open';}"
             + "    var items=[].slice.call(document.querySelectorAll('.think-mode-item'));"
             + "    for(var i=0;i<items.length;i++){"
             + "      var s=(items[i].innerText||'').replace(/\\s+/g,'');"
             + "      if(s.indexOf('深度')===0){items[i].click();S.think=1;return 'think-deep';}"
             + "    }"
             + "    return 'none';"
             + "  }"
             + "}"
             // ---- ② 新对话（侧栏收起时只有图标，没有文字）----
             + "if(!S.chat){"
             + "  var icon=document.querySelector('.new-session');"
             + "  if(icon&&icon.offsetHeight>0){icon.click();S.chat=1;return 'newchat-icon';}"
             + "  var bs=[].slice.call(document.querySelectorAll('button,div,span,a'));"
             + "  for(var j=0;j<bs.length;j++){var t=(bs[j].innerText||'').trim();"
             + "    if(t==='新对话'&&bs[j].offsetWidth>0){bs[j].click();S.chat=1;return 'newchat';}}"
             + "  return 'none';"
             + "}"
             + "return 'ready';"
             + "})()";
    }

    /** 上面要分好几轮才做完（打开菜单→选深度→点新对话），把重试次数放宽。 */
    @Override protected int preAskTries() { return 12; }

    /** 每次提问前把「这次已经调到深度、已经新开对话」的标记清掉，否则第二次就不干活了。 */
    @Override protected String preAskResetJs() { return "window.__mwGlm=null;"; }

}
