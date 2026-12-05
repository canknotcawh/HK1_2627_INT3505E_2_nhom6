import { useState, useRef, useEffect } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import ThemeToggle from "../ui/ThemeToggle";
import { Search, Library, UserCircle, LogOut, Clock, LayoutDashboard, Compass, Tags, ChevronDown, ArrowRight, MessageSquareWarning, ClipboardCheck } from "lucide-react";
import { Button } from "../ui/button";
import { useAuth } from "../../contexts/AuthContext";
import { fetchCategories, searchBooks, type BookDto } from "../../lib/books";
import { COMPLAINTS_SEEN_EVENT, fetchUnreadComplaintCount } from "../../lib/complaints";
import SearchSuggestionsDropdown from "../books/SearchSuggestionsDropdown";
import {
    getRecentSearches,
    saveRecentSearch,
    removeRecentSearch,
    clearRecentSearches,
} from "../../lib/search-history";

const navItem = (active: boolean) =>
    `flex h-9 items-center gap-1.5 rounded-lg px-2.5 text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
        active ? "bg-accent text-accent-foreground" : "text-foreground/80 hover:bg-muted hover:text-foreground"
    }`;
const menuItem =
    "flex w-full items-center gap-2.5 rounded-lg px-3 py-2 text-left text-sm hover:bg-accent hover:text-accent-foreground";

export default function NavBar() {
    const navigate = useNavigate();
    const { pathname } = useLocation();
    const { role, user, logout } = useAuth();
    const userId = user?.id;

    const [searchValue, setSearchValue] = useState('');
    const [suggestions, setSuggestions] = useState<BookDto[]>([]);
    const [suggestionsLoading, setSuggestionsLoading] = useState(false);
    const [isSuggestionsOpen, setIsSuggestionsOpen] = useState(false);
    const [recentSearches, setRecentSearches] = useState<string[]>(() => getRecentSearches(userId));

    const searchRef = useRef<HTMLDivElement>(null);
    const genreRef = useRef<HTMLDivElement>(null);
    const accountRef = useRef<HTMLDivElement>(null);
    const [genresOpen, setGenresOpen] = useState(false);
    const [genres, setGenres] = useState<string[] | null>(null);
    const [accountOpen, setAccountOpen] = useState(false);
    const isMember = role === 'user' || role === 'admin';
    const [unreadReports, setUnreadReports] = useState(0);

    // Số kết quả báo cáo rò rỉ chưa xem: tải khi đăng nhập, khi đổi trang và khi độc giả vừa xem xong
    useEffect(() => {
        if (!isMember) return;
        let cancelled = false;
        const load = () => fetchUnreadComplaintCount().then((count) => { if (!cancelled) setUnreadReports(count); }).catch(() => undefined);
        load();
        const onSeen = () => setUnreadReports(0);
        window.addEventListener(COMPLAINTS_SEEN_EVENT, onSeen);
        return () => { cancelled = true; window.removeEventListener(COMPLAINTS_SEEN_EVENT, onSeen); };
    }, [isMember, pathname]);
    const reqIdRef = useRef(0);

    // Refresh user-scoped search history when auth state changes
    useEffect(() => {
        const timer = setTimeout(() => {
            setRecentSearches(getRecentSearches(userId));
        }, 0);
        return () => clearTimeout(timer);
    }, [userId, role]);

    // Live search suggestions debounce
    useEffect(() => {
        const query = searchValue.trim();
        const curId = ++reqIdRef.current;

        const timer = setTimeout(async () => {
            if (!query) {
                setSuggestions([]);
                setSuggestionsLoading(false);
                return;
            }

            setSuggestionsLoading(true);
            try {
                const res = await searchBooks({ q: query, size: 8 });
                if (curId === reqIdRef.current) {
                    setSuggestions(res.content);
                }
            } catch (err) {
                if (curId === reqIdRef.current) {
                    console.error("Failed to fetch suggestions:", err);
                    setSuggestions([]);
                }
            } finally {
                if (curId === reqIdRef.current) {
                    setSuggestionsLoading(false);
                }
            }
        }, query ? 250 : 0);

        return () => clearTimeout(timer);
    }, [searchValue]);

    // Close on outside click or Escape key
    useEffect(() => {
        const handleClickOutside = (e: MouseEvent) => {
            if (searchRef.current && !searchRef.current.contains(e.target as Node)) {
                setIsSuggestionsOpen(false);
            }
        };

        const handleKeyDown = (e: KeyboardEvent) => {
            if (e.key === 'Escape') {
                setIsSuggestionsOpen(false);
            }
        };

        document.addEventListener('mousedown', handleClickOutside);
        document.addEventListener('keydown', handleKeyDown);
        return () => {
            document.removeEventListener('mousedown', handleClickOutside);
            document.removeEventListener('keydown', handleKeyDown);
        };
    }, []);

    // Đóng menu khi bấm ra ngoài hoặc nhấn Escape
    useEffect(() => {
        const close = (e: MouseEvent) => {
            if (genreRef.current && !genreRef.current.contains(e.target as Node)) setGenresOpen(false);
            if (accountRef.current && !accountRef.current.contains(e.target as Node)) setAccountOpen(false);
        };
        const onKey = (e: KeyboardEvent) => {
            if (e.key === 'Escape') {
                setGenresOpen(false);
                setAccountOpen(false);
            }
        };
        document.addEventListener('mousedown', close);
        document.addEventListener('keydown', onKey);
        return () => {
            document.removeEventListener('mousedown', close);
            document.removeEventListener('keydown', onKey);
        };
    }, []);

    const toggleGenres = () => {
        setGenresOpen((open) => !open);
        if (genres === null) {
            fetchCategories().then(setGenres).catch(() => setGenres([]));
        }
    };

    const goTo = (path: string) => {
        setGenresOpen(false);
        setAccountOpen(false);
        navigate(path);
    };

    const handleSearch = (e?: React.FormEvent, customQuery?: string) => {
        if (e) e.preventDefault();
        setIsSuggestionsOpen(false);
        const targetQuery = customQuery !== undefined ? customQuery : searchValue;
        const trimmed = targetQuery.trim();
        if (customQuery !== undefined) {
            setSearchValue(customQuery);
        }
        if (trimmed) {
            const updated = saveRecentSearch(trimmed, userId);
            setRecentSearches(updated);
            navigate(`/search?q=${encodeURIComponent(trimmed)}`);
        } else {
            navigate('/search');
        }
    };

    const handleSelectRecentSearch = (term: string) => {
        handleSearch(undefined, term);
    };

    const handleRemoveRecentSearch = (term: string) => {
        const updated = removeRecentSearch(term, userId);
        setRecentSearches(updated);
    };

    const handleClearRecentSearches = () => {
        clearRecentSearches(userId);
        setRecentSearches([]);
    };

    const handleHomeClick = () => {
        if (role === 'user' || role === 'admin') {
            navigate('/dashboard');
        } else {
            navigate('/');
        }
    };

    return (
        <header className="sticky top-0 z-50 w-full border-b border-gray-100 bg-white/80 backdrop-blur-md">
            <div className="container mx-auto px-4 h-16 flex items-center justify-between gap-4">
                {/* Logo, Brand */}
                <div className="flex items-center gap-2 cursor-pointer shrink-0" onClick={handleHomeClick}>
                    <div className="bg-primary p-1.5 rounded-lg">
                        <Library className="w-5 h-5 text-white" />
                    </div>
                    <span className="font-bold text-xl tracking-tight hidden sm:block">
                        Thư viện điện tử
                    </span>
                </div>

                {/* Search Bar with Suggestions */}
                <div ref={searchRef} className="relative flex-1 max-w-2xl mx-auto">
                    <form onSubmit={handleSearch}>
                        <div className="relative group">
                            <div className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none">
                                <Search className="h-4 w-4 text-gray-400 group-focus-within:text-primary" />
                            </div>
                            <input
                                type="text"
                                value={searchValue}
                                onChange={e => {
                                    setSearchValue(e.target.value);
                                    setIsSuggestionsOpen(true);
                                }}
                                onFocus={() => {
                                    setRecentSearches(getRecentSearches(userId));
                                    setIsSuggestionsOpen(true);
                                }}
                                className="block w-full pl-10 pr-4 py-2 border border-gray-200 rounded-full bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition-all text-sm"
                                placeholder="Tìm theo tên sách hoặc tác giả..."
                                aria-label="Tìm kiếm sách"
                            />
                        </div>
                    </form>
                    <SearchSuggestionsDropdown
                        isOpen={isSuggestionsOpen}
                        loading={suggestionsLoading}
                        suggestions={suggestions}
                        query={searchValue}
                        onSelectBook={(bookId) => {
                            setIsSuggestionsOpen(false);
                            navigate(`/books/${bookId}`);
                        }}
                        recentSearches={recentSearches}
                        onSelectRecentSearch={handleSelectRecentSearch}
                        onRemoveRecentSearch={handleRemoveRecentSearch}
                        onClearRecentSearches={handleClearRecentSearches}
                    />
                </div>

                {/* Điều hướng chính: Thể loại luôn có, các mục còn lại chỉ khi đã đăng nhập */}
                <nav aria-label="Điều hướng chính" className="flex shrink-0 items-center gap-0.5 sm:gap-1">
                    <div ref={genreRef} className="relative">
                        <button
                            type="button"
                            onClick={toggleGenres}
                            aria-expanded={genresOpen}
                            aria-haspopup="menu"
                            className={navItem(genresOpen || pathname.startsWith("/categories"))}
                        >
                            <Tags className="h-4 w-4" aria-hidden="true" />
                            <span className="hidden lg:inline">Thể loại</span>
                            <ChevronDown className={`h-3.5 w-3.5 transition-transform ${genresOpen ? "rotate-180" : ""}`} aria-hidden="true" />
                        </button>
                        {genresOpen && (
                            <div role="menu" className="absolute left-0 top-full z-50 mt-2 w-72 rounded-xl border border-border bg-popover p-2 shadow-lg">
                                {genres === null ? (
                                    <p className="px-3 py-2 text-sm text-muted-foreground">Đang tải thể loại…</p>
                                ) : genres.length === 0 ? (
                                    <p className="px-3 py-2 text-sm text-muted-foreground">Chưa có thể loại nào.</p>
                                ) : (
                                    <ul className="grid max-h-80 gap-0.5 overflow-y-auto">
                                        {genres.slice(0, 16).map((name) => (
                                            <li key={name}>
                                                <button
                                                    type="button"
                                                    role="menuitem"
                                                    onClick={() => goTo(`/search?category=${encodeURIComponent(name)}`)}
                                                    className="w-full truncate rounded-lg px-3 py-1.5 text-left text-sm hover:bg-accent hover:text-accent-foreground"
                                                    title={name}
                                                >
                                                    {name}
                                                </button>
                                            </li>
                                        ))}
                                    </ul>
                                )}
                                <button
                                    type="button"
                                    role="menuitem"
                                    onClick={() => goTo("/categories")}
                                    className="mt-1 flex w-full items-center justify-between rounded-lg border-t border-border px-3 pt-2.5 pb-1.5 text-sm font-semibold text-primary hover:underline"
                                >
                                    Xem tất cả thể loại <ArrowRight className="h-4 w-4" aria-hidden="true" />
                                </button>
                            </div>
                        )}
                    </div>
                    {isMember && (
                        <>
                            <button type="button" onClick={() => navigate("/dashboard")} className={navItem(pathname === "/dashboard")}>
                                <LayoutDashboard className="h-4 w-4" aria-hidden="true" />
                                <span className="hidden lg:inline">Tổng quan</span>
                            </button>
                            <button type="button" onClick={() => navigate("/explore")} className={navItem(pathname === "/explore")}>
                                <Compass className="h-4 w-4" aria-hidden="true" />
                                <span className="hidden lg:inline">Khám phá</span>
                            </button>
                            <button type="button" onClick={() => navigate("/history")} className={navItem(pathname === "/history")}>
                                <Clock className="h-4 w-4" aria-hidden="true" />
                                <span className="hidden lg:inline">Lịch sử</span>
                            </button>
                        </>
                    )}
                </nav>

                {/* Tài khoản */}
                <div className="flex shrink-0 items-center gap-2">
                    <ThemeToggle />
                    {isMember ? (
                        <div ref={accountRef} className="relative">
                            <button
                                type="button"
                                onClick={() => setAccountOpen((open) => !open)}
                                aria-expanded={accountOpen}
                                aria-haspopup="menu"
                                aria-label="Mở menu tài khoản"
                                className="relative flex h-9 items-center gap-1 rounded-full border border-border pl-1 pr-2 transition hover:bg-accent focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                            >
                                <UserCircle className="h-7 w-7 text-primary" aria-hidden="true" />
                                {isMember && unreadReports > 0 && <span className="absolute -right-0.5 -top-0.5 size-3 rounded-full border-2 border-background bg-primary" aria-label={`${unreadReports} kết quả báo cáo mới`} />}
                                <ChevronDown className="h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
                            </button>
                            {accountOpen && (
                                <div role="menu" className="absolute right-0 top-full z-50 mt-2 w-64 rounded-xl border border-border bg-popover p-1.5 shadow-lg">
                                    <div className="px-3 py-2">
                                        <p className="truncate text-sm font-semibold">{user?.fullName || "Tài khoản"}</p>
                                        <p className="truncate text-xs text-muted-foreground">{user?.email}</p>
                                    </div>
                                    <div className="my-1 border-t border-border" />
                                    <button type="button" role="menuitem" onClick={() => goTo("/profile")} className={menuItem}>
                                        <UserCircle className="h-4 w-4" aria-hidden="true" /> Hồ sơ cá nhân
                                    </button>
                                    <button type="button" role="menuitem" onClick={() => goTo("/complaint")} className={menuItem}>
                                        <MessageSquareWarning className="h-4 w-4" aria-hidden="true" /> Báo cáo rò rỉ
                                    </button>
                                    <button type="button" role="menuitem" onClick={() => goTo("/complaint/results")} className={menuItem}>
                                        <ClipboardCheck className="h-4 w-4" aria-hidden="true" /> Kết quả báo cáo{unreadReports > 0 && <span className="ml-auto rounded-full bg-primary px-2 py-0.5 text-xs font-semibold text-primary-foreground">{unreadReports} mới</span>}
                                    </button>
                                    <div className="my-1 border-t border-border" />
                                    <button
                                        type="button"
                                        role="menuitem"
                                        onClick={() => {
                                            setAccountOpen(false);
                                            logout();
                                            navigate("/");
                                        }}
                                        className={`${menuItem} text-destructive hover:bg-destructive/10`}
                                    >
                                        <LogOut className="h-4 w-4" aria-hidden="true" /> Đăng xuất
                                    </button>
                                </div>
                            )}
                        </div>
                    ) : (
                        <Button variant="brand" onClick={() => navigate("/login")} className="rounded-full px-5">
                            Đăng nhập
                        </Button>
                    )}
                </div>
            </div>
        </header>
    );
}
