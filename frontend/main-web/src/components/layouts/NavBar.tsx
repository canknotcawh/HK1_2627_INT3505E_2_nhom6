import { useState, useRef, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import ThemeToggle from "../ui/ThemeToggle";
import { Search, UserCircle, LogOut, ChevronDown, Menu, MessageSquareWarning } from "lucide-react";
import { Button } from "../ui/button";
import { useAuth } from "../../contexts/AuthContext";
import { searchBooks, type BookDto } from "../../lib/books";
import { useUnreadReports } from "../../lib/useUnreadReports";
import SearchSuggestionsDropdown from "../books/SearchSuggestionsDropdown";
import {
    getRecentSearches,
    saveRecentSearch,
    removeRecentSearch,
    clearRecentSearches,
} from "../../lib/search-history";

const menuItem =
    "flex w-full items-center gap-2.5 rounded-lg px-3 py-2 text-left text-sm hover:bg-accent hover:text-accent-foreground";

export default function NavBar({ onMenu }: { onMenu: () => void }) {
    const navigate = useNavigate();
    const { role, user, logout } = useAuth();
    const userId = user?.id;

    const [searchValue, setSearchValue] = useState('');
    const [suggestions, setSuggestions] = useState<BookDto[]>([]);
    const [suggestionsLoading, setSuggestionsLoading] = useState(false);
    const [isSuggestionsOpen, setIsSuggestionsOpen] = useState(false);
    const [recentSearches, setRecentSearches] = useState<string[]>(() => getRecentSearches(userId));

    const searchRef = useRef<HTMLDivElement>(null);
    const accountRef = useRef<HTMLDivElement>(null);
    const [accountOpen, setAccountOpen] = useState(false);
    const isMember = role === 'user' || role === 'admin';
    const unreadReports = useUnreadReports(isMember);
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
            if (accountRef.current && !accountRef.current.contains(e.target as Node)) setAccountOpen(false);
        };
        const onKey = (e: KeyboardEvent) => {
            if (e.key === 'Escape') {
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

    const goTo = (path: string) => {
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

    return (
        <header className="sticky top-0 z-20 w-full border-b border-border bg-background/80 backdrop-blur-md">
            <div className="flex h-16 items-center gap-3 px-4 md:px-8">
                <button type="button" onClick={onMenu} aria-label="Mở menu" className="rounded-lg p-2 hover:bg-muted lg:hidden">
                    <Menu className="size-5" aria-hidden="true" />
                </button>

                {/* Search Bar with Suggestions */}
                <div ref={searchRef} className="relative mx-auto min-w-0 max-w-2xl flex-1">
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
                                        <MessageSquareWarning className="h-4 w-4" aria-hidden="true" /> Báo cáo rò rỉ{unreadReports > 0 && <span className="ml-auto rounded-full bg-primary px-2 py-0.5 text-xs font-semibold text-primary-foreground">{unreadReports} mới</span>}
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
