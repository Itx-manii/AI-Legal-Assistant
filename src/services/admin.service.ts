import authService from './auth.service'

const API_URL = '/api/admin'

class AdminService {
  async getUsers() {
    const token = authService.getCurrentUser()?.token
    if (!token) throw new Error('No authentication token found')

    const response = await fetch(`${API_URL}/users`, {
      method: 'GET',
      headers: {
        'Authorization': `Bearer ${token}`,
        'Content-Type': 'application/json'
      }
    })

    if (!response.ok) {
      const errorText = await response.text()
      throw new Error(`Failed to load users: ${errorText}`)
    }

    return response.json()
  }

  async updateUserRole(userId: number, role: string) {
    const token = authService.getCurrentUser()?.token
    if (!token) throw new Error('No authentication token found')

    const response = await fetch(`${API_URL}/users/${userId}/role`, {
      method: 'PUT',
      headers: {
        'Authorization': `Bearer ${token}`,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({ role })
    })

    if (!response.ok) {
      let errorMessage = `Server returned ${response.status}`
      try {
        const errorJson = await response.json()
        errorMessage = errorJson.message || errorJson.error || JSON.stringify(errorJson)
      } catch {
        const errorText = await response.text().catch(() => '')
        if (errorText) errorMessage = errorText
      }
      throw new Error(errorMessage)
    }

    return response.json()
  }

  async updateUserBlockStatus(userId: number, blocked: boolean) {
    const token = authService.getCurrentUser()?.token
    if (!token) throw new Error('No authentication token found')

    const response = await fetch(`${API_URL}/users/${userId}/block?blocked=${blocked}`, {
      method: 'PUT',
      headers: {
        'Authorization': `Bearer ${token}`
      }
    })

    if (!response.ok) {
      const errorJson = await response.json().catch(() => ({}))
      throw new Error(errorJson.message || 'Failed to update user block status')
    }

    return response.json()
  }

  async deleteUser(userId: number) {
    const token = authService.getCurrentUser()?.token
    if (!token) throw new Error('No authentication token found')

    const response = await fetch(`${API_URL}/users/${userId}`, {
      method: 'DELETE',
      headers: {
        'Authorization': `Bearer ${token}`
      }
    })

    if (!response.ok) {
      const errorJson = await response.json().catch(() => ({}))
      throw new Error(errorJson.message || 'Failed to delete user')
    }

    return response.json()
  }
}

export default new AdminService()
