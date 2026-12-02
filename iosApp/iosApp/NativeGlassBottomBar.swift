import UIKit
import ComposeApp

/// 注册 iOS 26+ 原生 UIGlassEffect 悬浮液态玻璃底栏工厂，供 Compose Multiplatform 通过 UIKitView(placedAsOverlay = true) 渲染。
final class NativeGlassBottomBarFactory: NSObject, IosNativeGlassBottomBarFactory {
    static func register() {
        IosGlassBottomBarRegistry.shared.factory = NativeGlassBottomBarFactory()
    }

    func createView(
        items: [IosGlassTabItem],
        selectedIndex: Int32,
        isDark: Bool,
        primaryColorArgb: Int32,
        onSelect: @escaping (KotlinInt) -> Void
    ) -> UIView {
        if #available(iOS 26.0, *) {
            let view = Ios26LiquidGlassTabBarView()
            view.configure(
                items: items,
                selectedIndex: Int(selectedIndex),
                isDark: isDark,
                primaryColor: UIColor.fromArgb(primaryColorArgb),
                onSelect: { index in onSelect(KotlinInt(int: Int32(index))) }
            )
            return view
        }
        return UIView()
    }

    func updateView(
        view: UIView,
        items: [IosGlassTabItem],
        selectedIndex: Int32,
        isDark: Bool,
        primaryColorArgb: Int32,
        onSelect: @escaping (KotlinInt) -> Void
    ) {
        if #available(iOS 26.0, *), let barView = view as? Ios26LiquidGlassTabBarView {
            barView.configure(
                items: items,
                selectedIndex: Int(selectedIndex),
                isDark: isDark,
                primaryColor: UIColor.fromArgb(primaryColorArgb),
                onSelect: { index in onSelect(KotlinInt(int: Int32(index))) }
            )
        }
    }
}

@available(iOS 26.0, *)
private final class Ios26LiquidGlassTabBarView: UIView {
    private let effectView: UIVisualEffectView
    private let stackView = UIStackView()
    private var itemButtons: [Ios26GlassTabButton] = []
    private var onSelectHandler: ((Int) -> Void)?
    private var lastSignature: String = ""

    override init(frame: CGRect) {
        let glassEffect = UIGlassEffect(style: .regular)
        glassEffect.isInteractive = true
        self.effectView = UIVisualEffectView(effect: glassEffect)
        super.init(frame: frame)
        backgroundColor = .clear

        effectView.translatesAutoresizingMaskIntoConstraints = false
        effectView.cornerConfiguration = .capsule()
        addSubview(effectView)

        stackView.axis = .horizontal
        stackView.distribution = .fillEqually
        stackView.alignment = .fill
        stackView.spacing = 4
        stackView.translatesAutoresizingMaskIntoConstraints = false
        effectView.contentView.addSubview(stackView)

        NSLayoutConstraint.activate([
            effectView.leadingAnchor.constraint(equalTo: leadingAnchor),
            effectView.trailingAnchor.constraint(equalTo: trailingAnchor),
            effectView.topAnchor.constraint(equalTo: topAnchor),
            effectView.bottomAnchor.constraint(equalTo: bottomAnchor),

            stackView.leadingAnchor.constraint(equalTo: effectView.contentView.leadingAnchor, constant: 6),
            stackView.trailingAnchor.constraint(equalTo: effectView.contentView.trailingAnchor, constant: -6),
            stackView.topAnchor.constraint(equalTo: effectView.contentView.topAnchor, constant: 5),
            stackView.bottomAnchor.constraint(equalTo: effectView.contentView.bottomAnchor, constant: -5),
        ])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func configure(
        items: [IosGlassTabItem],
        selectedIndex: Int,
        isDark: Bool,
        primaryColor: UIColor,
        onSelect: @escaping (Int) -> Void
    ) {
        self.onSelectHandler = onSelect
        overrideUserInterfaceStyle = isDark ? .dark : .light

        let signature = items.map { $0.id }.joined(separator: ",")
        if signature != lastSignature {
            lastSignature = signature
            itemButtons.forEach {
                stackView.removeArrangedSubview($0)
                $0.removeFromSuperview()
            }
            itemButtons = items.enumerated().map { idx, item in
                let button = Ios26GlassTabButton(tabId: item.id, index: idx) { [weak self] tapped in
                    self?.onSelectHandler?(tapped)
                }
                stackView.addArrangedSubview(button)
                return button
            }
        }

        for (idx, item) in items.enumerated() where idx < itemButtons.count {
            itemButtons[idx].update(
                label: item.label,
                selected: idx == selectedIndex,
                showBadge: item.showBadge,
                isDark: isDark,
                primaryColor: primaryColor
            )
        }
    }
}

@available(iOS 26.0, *)
private final class Ios26GlassTabButton: UIControl {
    private let tabId: String
    private let index: Int
    private let onTap: (Int) -> Void

    private let pillView = UIView()
    private let iconView = UIImageView()
    private let titleLabel = UILabel()
    private let badgeDot = UIView()

    init(tabId: String, index: Int, onTap: @escaping (Int) -> Void) {
        self.tabId = tabId
        self.index = index
        self.onTap = onTap
        super.init(frame: .zero)
        backgroundColor = .clear

        pillView.isUserInteractionEnabled = false
        pillView.translatesAutoresizingMaskIntoConstraints = false
        pillView.cornerConfiguration = .capsule()
        addSubview(pillView)

        iconView.contentMode = .scaleAspectFit
        iconView.isUserInteractionEnabled = false
        iconView.translatesAutoresizingMaskIntoConstraints = false

        badgeDot.backgroundColor = .systemRed
        badgeDot.layer.cornerRadius = 4
        badgeDot.isHidden = true
        badgeDot.isUserInteractionEnabled = false
        badgeDot.translatesAutoresizingMaskIntoConstraints = false

        titleLabel.font = .systemFont(ofSize: 11, weight: .medium)
        titleLabel.textAlignment = .center
        titleLabel.isUserInteractionEnabled = false
        titleLabel.translatesAutoresizingMaskIntoConstraints = false

        let contentStack = UIStackView(arrangedSubviews: [iconView, titleLabel])
        contentStack.axis = .vertical
        contentStack.alignment = .center
        contentStack.spacing = 2
        contentStack.isUserInteractionEnabled = false
        contentStack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(contentStack)
        addSubview(badgeDot)

        NSLayoutConstraint.activate([
            pillView.leadingAnchor.constraint(equalTo: leadingAnchor),
            pillView.trailingAnchor.constraint(equalTo: trailingAnchor),
            pillView.topAnchor.constraint(equalTo: topAnchor),
            pillView.bottomAnchor.constraint(equalTo: bottomAnchor),

            iconView.widthAnchor.constraint(equalToConstant: 21),
            iconView.heightAnchor.constraint(equalToConstant: 21),

            contentStack.centerXAnchor.constraint(equalTo: centerXAnchor),
            contentStack.centerYAnchor.constraint(equalTo: centerYAnchor),

            badgeDot.widthAnchor.constraint(equalToConstant: 8),
            badgeDot.heightAnchor.constraint(equalToConstant: 8),
            badgeDot.topAnchor.constraint(equalTo: iconView.topAnchor, constant: -2),
            badgeDot.trailingAnchor.constraint(equalTo: iconView.trailingAnchor, constant: 4),
        ])

        addTarget(self, action: #selector(handleTap), for: .touchUpInside)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    @objc private func handleTap() {
        onTap(index)
    }

    func update(label: String, selected: Bool, showBadge: Bool, isDark: Bool, primaryColor: UIColor) {
        titleLabel.text = label
        titleLabel.font = .systemFont(ofSize: 11, weight: selected ? .semibold : .medium)
        badgeDot.isHidden = !showBadge

        let symbolName = symbolNameFor(tabId: tabId, selected: selected)
        let config = UIImage.SymbolConfiguration(pointSize: 18, weight: selected ? .semibold : .regular)
        iconView.image = UIImage(systemName: symbolName, withConfiguration: config)

        let inactiveColor: UIColor = isDark ? UIColor.white.withAlphaComponent(0.75) : UIColor.label.withAlphaComponent(0.68)
        let tint = selected ? primaryColor : inactiveColor
        iconView.tintColor = tint
        titleLabel.textColor = tint

        let targetBg: UIColor
        if selected {
            targetBg = isDark ? UIColor.white.withAlphaComponent(0.18) : primaryColor.withAlphaComponent(0.14)
        } else {
            targetBg = .clear
        }
        UIView.animate(withDuration: 0.2) {
            self.pillView.backgroundColor = targetBg
        }
    }

    private func symbolNameFor(tabId: String, selected: Bool) -> String {
        switch tabId {
        case "TODAY":
            return "calendar.day.timeline.left"
        case "WEEK":
            return selected ? "tablecells.fill" : "tablecells"
        case "CALENDAR":
            return "calendar"
        default:
            return selected ? "person.crop.circle.fill" : "person.crop.circle"
        }
    }
}

private extension UIColor {
    static func fromArgb(_ argb: Int32) -> UIColor {
        let value = UInt32(bitPattern: argb)
        let a = CGFloat((value >> 24) & 0xFF) / 255.0
        let r = CGFloat((value >> 16) & 0xFF) / 255.0
        let g = CGFloat((value >> 8) & 0xFF) / 255.0
        let b = CGFloat(value & 0xFF) / 255.0
        return UIColor(red: r, green: g, blue: b, alpha: a)
    }
}
