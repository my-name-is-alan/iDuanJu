import AVFoundation
import AVKit
import SwiftUI

/// Ordered text / image / video blocks supplied by an idj1 video plugin.
/// The App owns presentation and playback; the plugin only supplies validated content and order.
struct RichDetailBlocks: View {
    let blocks: [HGDetailBlock]
    let source: DramaSource
    let articleTitle: String
    let articleCover: String

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ForEach(blocks) { block in
                switch block.content {
                case .text(let text, let style):
                    Text(text)
                        .font(.system(size: style == .heading ? 20 : 15, weight: style == .heading ? .bold : .regular))
                        .foregroundStyle(style == .heading ? STVTheme.text : STVTheme.secondary)
                        .lineSpacing(style == .heading ? 2 : 6)
                        .fixedSize(horizontal: false, vertical: true)
                        .textSelection(.enabled)
                        .padding(.horizontal, 20)
                        .padding(.top, style == .heading ? 6 : 0)
                        .accessibilityIdentifier("detail.block.text.\(block.id)")

                case .image(let url, let caption):
                    RichDetailImage(url: url, caption: caption)
                        .accessibilityIdentifier("detail.block.image.\(block.id)")

                case .video(let stream, let poster, let caption):
                    NavigationLink(value: richPlayRoute(blockID: block.id, stream: stream, poster: poster, caption: caption)) {
                        RichDetailVideoCard(poster: poster, caption: caption)
                    }
                    .buttonStyle(PressScale(scale: 0.985))
                        .accessibilityIdentifier("detail.block.video.\(block.id)")
                }
            }
        }
        .padding(.top, 16)
        .accessibilityIdentifier("detail.blocks")
    }

    /// Wrap one video block as a one-episode, one-line title. The existing player receives the
    /// already validated stream through its normal resolver, so no second inline player exists.
    private func richPlayRoute(blockID: Int, stream: HGStream, poster: String, caption: String) -> Route {
        let title = caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? "\(articleTitle) · 正文视频" : caption
        let episode = HGEpisode(ep: 1, vid: "rich-\(blockID)", duration: 0, title: "正文视频")
        let line = HGPlayLine(id: "rich", name: "正文视频", episodes: [episode])
        let detail = HGSeriesDetail(
            source: source,
            seriesId: "\(articleTitle.hashValue)#rich-\(blockID)",
            title: title,
            cover: poster.isEmpty ? articleCover : poster,
            author: nil,
            actors: [],
            onlineTime: 0,
            totalEps: 1,
            episodes: [episode],
            lines: [line]
        )
        let series = HGSeries(
            source: source,
            seriesId: detail.seriesId,
            title: title,
            cover: detail.cover,
            episodeCount: 1,
            orientation: "landscape"
        )
        return .richPlay(series, detail, stream)
    }
}

private struct RichDetailImage: View {
    let url: String
    let caption: String
    @State private var image: UIImage?
    @State private var failed = false

    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            Group {
                if let image {
                    Image(uiImage: image)
                        .resizable()
                        .interpolation(.high)
                        .scaledToFit()
                } else if failed {
                    VStack(spacing: 8) {
                        Image(systemName: "photo.badge.exclamationmark")
                        Text("图片加载失败")
                    }
                    .font(.footnote)
                    .foregroundStyle(STVTheme.secondary)
                    .frame(maxWidth: .infinity, minHeight: 150)
                } else {
                    ShimmerBlock(corner: 16)
                        .frame(maxWidth: .infinity, minHeight: 180)
                }
            }
            .frame(maxWidth: .infinity)
            .frame(maxHeight: 780)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(STVTheme.hairline, lineWidth: 0.6)
            }
            .padding(.horizontal, 12)

            if !caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Text(caption)
                    .font(.caption)
                    .foregroundStyle(STVTheme.tertiary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 20)
            }
        }
        .task(id: url) {
            guard !url.isEmpty else {
                failed = true
                return
            }
            do {
                image = try await CoverStore.shared.image(url: url, maxPixelSize: 2200)
                failed = false
            } catch {
                if !Task.isCancelled { failed = true }
            }
        }
    }
}

private struct RichDetailVideoCard: View {
    let poster: String
    let caption: String

    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            ZStack {
                if poster.isEmpty {
                    LinearGradient(
                        colors: [STVTheme.elevated, STVTheme.bg],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                } else {
                    CoverImage(url: poster) { _ in
                        LinearGradient(
                            colors: [STVTheme.elevated, STVTheme.bg],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    }
                }

                LinearGradient(
                    colors: [.black.opacity(0.06), .black.opacity(0.38)],
                    startPoint: .top,
                    endPoint: .bottom
                )

                Image(systemName: "play.fill")
                    .font(.system(size: 24, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 58, height: 58)
                    .background(.black.opacity(0.48), in: Circle())
            }
            .aspectRatio(16 / 9, contentMode: .fit)
            .background(Color.black)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(.white.opacity(0.12), lineWidth: 0.6)
            }
            .padding(.horizontal, 12)
            .accessibilityLabel("播放视频")

            if !caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Text(caption)
                    .font(.caption)
                    .foregroundStyle(STVTheme.tertiary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 20)
            }
        }
    }
}
