//
//  Creds.swift
//  商贸助手 · iOS
//
//  账号密码存 Keychain（对应安卓的 Creds.java + EncryptedSharedPreferences）。
//  门户（江苏商贸 WebVPN/CAS）和学习通分开存，互不覆盖。
//
import Foundation
import Security

enum CredRealm: String {
    case portal
    case cx
}

final class Creds {

    private let service = "cn.tgu.shangmao2.creds"

    func user(realm: CredRealm) -> String {
        read("\(realm.rawValue).user") ?? ""
    }

    func pass(realm: CredRealm) -> String {
        read("\(realm.rawValue).pass") ?? ""
    }

    func has(_ realm: CredRealm) -> Bool {
        !user(realm: realm).isEmpty && !pass(realm: realm).isEmpty
    }

    func save(realm: CredRealm, user: String, pass: String) {
        write("\(realm.rawValue).user", user)
        write("\(realm.rawValue).pass", pass)
    }

    func clear(realm: CredRealm) {
        delete("\(realm.rawValue).user")
        delete("\(realm.rawValue).pass")
    }

    // MARK: - Keychain

    private func query(_ key: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
    }

    private func read(_ key: String) -> String? {
        var item: CFTypeRef?
        let status = SecItemCopyMatching(query(key) as CFDictionary, &item)
        guard status == errSecSuccess, let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private func write(_ key: String, _ value: String) {
        let data = Data(value.utf8)
        let attrs: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key,
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlock
        ]
        SecItemDelete(attrs as CFDictionary)
        SecItemAdd(attrs as CFDictionary, nil)
    }

    private func delete(_ key: String) {
        let attrs: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key
        ]
        SecItemDelete(attrs as CFDictionary)
    }
}
