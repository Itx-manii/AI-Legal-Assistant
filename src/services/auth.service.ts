
const API_URL = '/api/auth';


class AuthService {
    async login(user: any) {
        const response = await fetch(API_URL + '/login', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({
                username: user.username,
                password: user.password
            })
        });

        if (response.ok) {
            const data = await response.json();
            if (data.token) {
                localStorage.setItem('user', JSON.stringify(data));
            }
            return data;
        } else {
            const error = await response.json();
            throw new Error(error.message || 'Login failed');
        }
    }

    logout() {
        localStorage.removeItem('user');
    }

    async register(user: any) {
        const response = await fetch(API_URL + '/signup', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({
                username: user.username,
                email: user.email,
                password: user.password
            })
        });

        if (!response.ok) {
            const error = await response.json();
            throw new Error(error.message || 'Signup failed');
        }
        return await response.json();
    }

    getCurrentUser() {
        const userStr = localStorage.getItem('user');
        if (userStr) {
            return JSON.parse(userStr);
        }
        return null;
    }

    async googleLogin(token: string) {
        const response = await fetch(API_URL + '/google', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({ token })
        });

        if (response.ok) {
            const data = await response.json();
            if (data.token) {
                localStorage.setItem('user', JSON.stringify(data));
            }
            return data;
        } else {
            const error = await response.json();
            throw new Error(error.message || 'Google Login failed');
        }
    }

}

export default new AuthService();
