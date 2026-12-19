//
//  Bridge.swift
//  商贸助手 · iOS
//
//  H5 里调用的是 window.TguNative.xxx(...)，安卓那边是 addJavascriptInterface。
//  iOS 没有这个机制，所以这里注入一段 JS 垫片，把 TguNative 的每个方法转成
//  webkit.messageHandlers.tgu.postMessage(JSON)，原生处理完再回调 TguResult.xxx。
//
//  同步返回值的几个方法（credUser / storageInfo / isBackgroundAllowed / logoData）
//  由原生在页面加载完成时预先写进 window.__TGU_CACHE，垫片直接读缓存，保证 H5 不用改成异步。
//
import Foundation

enum BridgeJS {

    /// 返回值的缓存，页面加载完成后由 Swift 侧填好
    static func cacheJS(credUser: String, storageInfo: String, backgroundAllowed: Bool,
                        logoData: String, version: String, nickname: String) -> String {
        let logo = logoData.isEmpty ? "null" : jsString(logoData)
        return """
        (function(){
          window.__TGU_CACHE = {
            credUser: \(jsString(credUser)),
            storageInfo: \(jsString(storageInfo)),
            bgAllowed: \(backgroundAllowed ? "true" : "false"),
            logo: \(logo),
            version: \(jsString(version)),
            nick: \(jsString(nickname))
          };
          if (window.TGU_SETVER) window.TGU_SETVER(window.__TGU_CACHE.version);
          if (window.TGU_SETNAME && window.__TGU_CACHE.nick) window.TGU_SETNAME(window.__TGU_CACHE.nick);
        })();
        """
    }

    /// TguNative 垫片（只注入一次）
    static let shim = """
    (function(){
      if (window.TguNative) return;
      function post(name, args) {
        try {
          window.webkit.messageHandlers.tgu.postMessage({ fn: name, args: args || [] });
        } catch (e) {}
      }
      function cache() { return window.__TGU_CACHE || {}; }
      window.TguNative = {
        openJw: function (mode, payload) { post('openJw', [mode || 'admin', payload || '']); },
        notify: function (title, body) { post('notify', [title || '', body || '']); },
        scheduleAlarms: function (json) { post('scheduleAlarms', [json || '[]']); },
        copy: function (text) { post('copy', [text || '']); },
        openExternal: function (url) { post('openExternal', [url || '']); },
        openUrl: function (url) { post('openUrl', [url || '']); },
        openWelcome: function () { post('openWelcome', []); },
        openBackgroundPermission: function () { post('openBackground', []); },
        requestStorage: function () { post('requestStorage', []); },
        pickLogo: function () { post('pickLogo', []); },
        resetLogo: function () { post('resetLogo', []); },
        makeReport: function (payload) { post('makeReport', [payload || '{}']); },
        credUser: function () { return cache().credUser || '' ; },
        storageInfo: function () { return cache().storageInfo || '1|Documents'; },
        isBackgroundAllowed: function () { return !!cache().bgAllowed; },
        logoData: function () { return cache().logo || ''; },
        // ---- 以下为 H5 新版功能在 iOS 的占位：点击不报错，提示暂不支持 ----
        cxRun: function () { post('notify', ['iOS 版', '刷课暂未接入']); },
        cxRunAll: function () { post('notify', ['iOS 版', '刷课暂未接入']); },
        cxProbeAll: function () { },
        cxRunState: function () { return '{}'; },
        cxProgress: function () { return '{}'; },
        cxStatus: function () { return '{}'; },
        cxNotices: function () { return '[]'; },
        cxSchedule: function () { post('notify', ['iOS 版', '定时刷课暂未接入']); },
        cxCourses: function () { return '[]'; },
        cxLogin: function () { post('openCxStudy', []); },
        openCxLogin: function () { post('openCxStudy', []); },
        openCxStudy: function () { post('openCxStudy', []); },
        openCxSmsLogin: function () { post('openCxStudy', []); },
        openCxSign: function () { post('openCxStudy', []); },
        openCxWeb: function () { post('openCxStudy', []); },
        apiStudy: function () { },
        apiStudyAll: function () { },
        refreshCourses: function () { post('openJw', ['admin', '']); },
        updateWidget: function () { },
        openPickup: function (k) { post('openPickup', [k || '']); },
        pgScan: function () { post('notify', ['iOS 版', '洗衣扫码暂未接入']); },
        pgQuery: function () { },
        pgSendCode: function () { },
        pgLogin: function () { },
        pgLogged: function () { return false; },
        pgBuy: function () { },
        pgPay: function () { },
        pgPayStatus: function () { },
        pgWatch: function () { },
        pgOpen: function () { }
      };
    })();
    """

    static func jsString(_ s: String) -> String {
        let escaped = s
            .replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\"", with: "\\\"")
            .replacingOccurrences(of: "\n", with: "\\n")
            .replacingOccurrences(of: "\r", with: "")
        return "\"\(escaped)\""
    }
}
