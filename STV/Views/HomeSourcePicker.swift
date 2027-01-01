import SwiftUI

/// 「切换片源」面板：把首页所有可用片源按类型分组平铺出来，搜索 + 一点即切。
/// 顶栏芯片数量多（几十个插件）时不用再横向找芯片。
struct HomeSourcePickerSheet: View {
    struct Section: Identifiable {
        let id: String
        let title: String
        let icon: String
        let tint: Color
        let soft: Color
        let items: [HomeSource]
    }

    let sections: [Section]
    let current: HomeSource
    let onPick: (HomeSource) -> Void

    @ObservedObject private var pluginStore = PluginStore.shared
    @State private var query = ""

    init(sections: [Section], current: HomeSource, onPick: @escaping (HomeSource) -> Void) {
        self.sections = sections
        self.current = current
        self.onPick = onPick
    }

    private var total: Int { sections.reduce(0) { $0 + $1.items.count } }

    private var filtered: [Section] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return sections }
        return sections.compactMap { sec in
            let items = sec.items.filter {
                $0.label.localizedCaseInsensitiveContains(q)
                    || $0.categoryTag.localizedCaseInsensitiveContains(q)
            }
            guard !items.isEmpty else { return nil }
            return Section(id: sec.id, title: sec.title, icon: sec.icon, tint: sec.tint, soft: sec.soft, items: items)
        }
    }

    private func isAdult(_ s: HomeSource) -> Bool {
        guard case .site(let ds) = s, let pid = ds.pluginID else { return false }
        return pluginStore.plugin(pid)?.manifest.adult ?? false
    }

    var body: some View {
        DSSheet("切换片源", subtitle: "共 \(total) 个 · 点一下直接切换") {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    DSTextField("搜索片源名…", text: $query, icon: "magnifyingglass")
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()

                    if filtered.isEmpty {
                        Text("没有匹配的片源")
                            .font(.system(size: 13.5))
                            .foregroundStyle(STVTheme.secondary)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .padding(.top, 40)
                    }

                    ForEach(filtered) { sec in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 6) {
                                Image(systemName: sec.icon)
                                    .font(.system(size: 11.5, weight: .semibold))
                                    .foregroundStyle(sec.tint)
                                Text(sec.title)
                                    .font(.system(size: 12.5, weight: .semibold))
                                    .foregroundStyle(STVTheme.secondary)
                                Text("\(sec.items.count)")
                                    .font(.system(size: 11, weight: .bold, design: .monospaced))
                                    .foregroundStyle(sec.tint)
                                    .padding(.horizontal, 6).padding(.vertical, 1)
                                    .background(sec.soft, in: Capsule())
                            }
                            .padding(.leading, 2)

                            VStack(spacing: 6) {
                                ForEach(sec.items) { item in
                                    row(item)
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 4)
                .padding(.bottom, 28)
            }
        }
        .dsSheetChrome([.large], indicator: .visible)
    }

    @ViewBuilder
    private func row(_ item: HomeSource) -> some View {
        let on = item == current
        Button {
            DS.tick()
            onPick(item)
        } label: {
            HStack(spacing: 9) {
                Text(item.label)
                    .font(.system(size: 14.5, weight: on ? .bold : .medium))
                    .foregroundStyle(on ? STVTheme.accent : STVTheme.text)
                    .lineLimit(1)
                if isAdult(item) {
                    Text("18+")
                        .font(.system(size: 10, weight: .bold, design: .monospaced))
                        .foregroundStyle(STVTheme.accentWarm)
                        .padding(.horizontal, 5).padding(.vertical, 1)
                        .background(STVTheme.accentWarm.opacity(0.14), in: Capsule())
                }
                Spacer(minLength: 6)
                if on {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(STVTheme.accent)
                }
            }
            .padding(.horizontal, 14)
            .frame(height: 44)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(on ? STVTheme.accentSoft : STVTheme.glass)
                    .overlay {
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(on ? STVTheme.accentLine : STVTheme.cardBorder, lineWidth: 0.8)
                    }
            }
            .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(GlassPress())
        .accessibilityIdentifier("home.sourcepicker.row.\(item.key)")
    }
}
